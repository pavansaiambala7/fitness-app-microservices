package com.fitness.aiservice.rag;

import com.fitness.aiservice.config.AiProperties;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.Tokenizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the markdown knowledge base into embeddable chunks.
 *
 * <p>Two-stage, structure-aware splitting: first on markdown headings, so a chunk never
 * straddles two unrelated topics; then recursively (paragraph, line, word) with overlap.
 * <b>Sizes are measured in tokens</b> with the embedding model's own tokenizer -
 * all-MiniLM-L6-v2 silently truncates past 256 WordPiece tokens, so a character-sized chunk
 * could lose its tail from the vector with no error anywhere. Each chunk is prefixed with
 * {@code Document > Section}, which is embedded with the body and helps short queries match.
 *
 * <p>Documents are independent, so they are chunked in parallel on the supplied
 * {@link Executor}, one task per file. The results are joined in submission order, so the
 * output is the same as a sequential run.
 */
public class UnstructuredChunkingService {

    private static final Logger log = LoggerFactory.getLogger(UnstructuredChunkingService.class);
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final String DEFAULT_SECTION = "Overview";
    private static final String KNOWLEDGE_PATTERN = "classpath*:knowledge/**/*.*";

    private final Tokenizer tokenizer;
    private final AiProperties.Chunking settings;
    private final Executor executor;

    public UnstructuredChunkingService(Tokenizer tokenizer, AiProperties.Chunking settings, Executor executor) {
        this.tokenizer = tokenizer;
        this.settings = settings;
        this.executor = executor;
    }

    public List<TextSegment> loadAndChunkAllKnowledgeDocuments() {
        Resource[] resources;
        try {
            resources = new PathMatchingResourcePatternResolver().getResources(KNOWLEDGE_PATTERN);
        } catch (IOException e) {
            log.error("Could not list knowledge resources", e);
            return List.of();
        }

        List<CompletableFuture<List<TextSegment>>> tasks = Arrays.stream(resources)
                .filter(Resource::isReadable)
                .filter(resource -> isKnowledgeFile(resource.getFilename()))
                .map(resource -> CompletableFuture.supplyAsync(() -> chunkResource(resource), executor))
                .toList();

        List<TextSegment> all = new ArrayList<>();
        tasks.forEach(task -> all.addAll(task.join())); // join in order: deterministic output
        log.info("Chunked {} knowledge documents into {} segments", tasks.size(), all.size());
        return all;
    }

    private List<TextSegment> chunkResource(Resource resource) {
        String filename = resource.getFilename();
        // try-with-resources: the classpath stream is closed even if reading fails.
        try (InputStream in = resource.getInputStream()) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return chunkUnstructuredText(text, filename, determineCategory(resource, filename));
        } catch (IOException e) {
            log.error("Failed to read knowledge file {}: {}", filename, e.getMessage());
            return List.of();
        } catch (UncheckedIOException e) {
            log.error("Failed to chunk knowledge file {}: {}", filename, e.getMessage());
            return List.of();
        }
    }

    public List<TextSegment> chunkUnstructuredText(String rawText, String sourceName, String category) {
        if (rawText == null || rawText.isBlank()) {
            return List.of();
        }
        String normalisedCategory = category != null ? category.toUpperCase(Locale.ROOT) : "GENERAL";
        String documentTitle = extractDocumentTitle(rawText, sourceName);
        DocumentSplitter splitter = DocumentSplitters.recursive(
                settings.maxSegmentTokens(), settings.maxOverlapTokens(), tokenizer);

        // total_chunks is only known once the whole document is split, so metadata is
        // attached in a second pass.
        List<PendingChunk> pending = new ArrayList<>();
        for (Section section : splitIntoSections(rawText)) {
            if (section.body().isBlank()) {
                continue;
            }
            Document sectionDoc = Document.from(section.body(), Metadata.from("source", sourceName));
            for (TextSegment raw : splitter.split(sectionDoc)) {
                String body = raw.text().trim();
                if (body.length() >= settings.minChunkChars()) {
                    pending.add(new PendingChunk(section.heading(), documentTitle + " > " + section.heading() + "\n" + body));
                }
            }
        }

        List<TextSegment> enriched = new ArrayList<>(pending.size());
        for (int index = 0; index < pending.size(); index++) {
            PendingChunk chunk = pending.get(index);
            Map<String, Object> meta = new HashMap<>();
            meta.put("source", sourceName);
            meta.put("category", normalisedCategory);
            meta.put("document", documentTitle);
            meta.put("section", chunk.section());
            meta.put("chunk_index", index);
            meta.put("total_chunks", pending.size());
            meta.put("char_length", chunk.text().length());
            meta.put("token_count", tokenizer.estimateTokenCountInText(chunk.text()));
            meta.put("content_hash", sha256(chunk.text()));
            enriched.add(TextSegment.from(chunk.text(), Metadata.from(meta)));
        }
        return enriched;
    }

    /** Splits on headings, keeping each heading with its body. Text before the first heading is kept. */
    private static List<Section> splitIntoSections(String rawText) {
        List<Section> sections = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        String heading = DEFAULT_SECTION;

        for (String line : rawText.split("\\R")) {
            Matcher matcher = HEADING.matcher(line);
            if (matcher.matches()) {
                if (current.toString().isBlank() && sections.isEmpty()) {
                    heading = matcher.group(2).trim(); // leading heading: adopt it
                    current.setLength(0);
                    continue;
                }
                sections.add(new Section(heading, current.toString()));
                heading = matcher.group(2).trim();
                current.setLength(0);
            } else {
                current.append(line).append('\n');
            }
        }
        sections.add(new Section(heading, current.toString()));
        return sections;
    }

    private static String extractDocumentTitle(String rawText, String sourceName) {
        for (String line : rawText.split("\\R")) {
            Matcher matcher = HEADING.matcher(line);
            if (matcher.matches() && matcher.group(1).length() == 1) {
                return matcher.group(2).trim();
            }
        }
        return sourceName.replaceAll("\\.(md|txt)$", "").replace('_', ' ').replace('-', ' ');
    }

    /**
     * Category from the folder directly under {@code knowledge/}, not from a substring match
     * on the absolute path - a checkout living under a folder called "diet" would otherwise
     * misclassify every document.
     */
    String determineCategory(Resource resource, String filename) {
        String path;
        try {
            path = resource.getURI().toString().replace('\\', '/');
        } catch (IOException e) {
            path = filename;
        }
        int marker = path.lastIndexOf("knowledge/");
        if (marker >= 0) {
            String relative = path.substring(marker + "knowledge/".length());
            int slash = relative.indexOf('/');
            if (slash > 0) {
                String folder = relative.substring(0, slash).toLowerCase(Locale.ROOT);
                if (folder.contains("diet") || folder.contains("nutrition")) return "DIET";
                if (folder.contains("workout") || folder.contains("training")) return "WORKOUT";
                return folder.toUpperCase(Locale.ROOT);
            }
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.contains("diet") || lower.contains("nutrition")) return "DIET";
        if (lower.contains("workout") || lower.contains("strength") || lower.contains("running")) return "WORKOUT";
        return "GENERAL";
    }

    public List<RagDtos.Chunk> toChunks(List<TextSegment> segments) {
        List<RagDtos.Chunk> chunks = new ArrayList<>(segments.size());
        for (int i = 0; i < segments.size(); i++) {
            TextSegment segment = segments.get(i);
            Metadata meta = segment.metadata();
            String source = metaString(meta, "source", "unknown");
            String category = metaString(meta, "category", "GENERAL");
            int chunkIndex = metaInt(meta, "chunk_index", i);

            Map<String, String> metaMap = new HashMap<>();
            meta.toMap().forEach((key, value) -> metaMap.put(key, String.valueOf(value)));

            chunks.add(new RagDtos.Chunk(
                    category.toLowerCase(Locale.ROOT) + "-" + source.replaceAll("\\.(md|txt)$", "") + "-chunk-" + chunkIndex,
                    category,
                    source,
                    metaString(meta, "document", source),
                    metaString(meta, "section", DEFAULT_SECTION),
                    segment.text(),
                    segment.text().length(),
                    metaInt(meta, "token_count", tokenizer.estimateTokenCountInText(segment.text())),
                    chunkIndex,
                    metaInt(meta, "total_chunks", segments.size()),
                    metaMap));
        }
        return chunks;
    }

    private static boolean isKnowledgeFile(String filename) {
        return filename != null && (filename.endsWith(".md") || filename.endsWith(".txt"));
    }

    private static String metaString(Metadata meta, String key, String fallback) {
        String value = meta.getString(key);
        return value != null ? value : fallback;
    }

    private static int metaInt(Metadata meta, String key, int fallback) {
        Integer value = meta.getInteger(key);
        return value != null ? value : fallback;
    }

    static String sha256(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash); // Java 17+: no hand-rolled hex loop
        } catch (NoSuchAlgorithmException e) {
            // Every JVM is required to ship SHA-256, so this cannot happen.
            throw new IllegalStateException(e);
        }
    }

    private record Section(String heading, String body) {
    }

    private record PendingChunk(String section, String text) {
    }
}
