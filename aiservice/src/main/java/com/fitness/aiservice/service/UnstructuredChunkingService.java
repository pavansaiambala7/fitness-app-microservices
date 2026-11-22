package com.fitness.aiservice.service;

import com.fitness.aiservice.dto.ChunkDTO;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.Tokenizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the markdown knowledge base into embeddable chunks.
 *
 * <p>Two-stage, structure-aware splitting:
 *
 * <ol>
 *   <li><b>Section pass.</b> The document is cut on its markdown headings, so a
 *       chunk never straddles two unrelated topics. Flat character splitting -
 *       what this class did before - regularly produced chunks whose first half
 *       was about hydration and second half about deload weeks, and such a chunk
 *       embeds to a point that is near neither topic.</li>
 *   <li><b>Size pass.</b> Each section is then split recursively (paragraph, then
 *       line, then word) with overlap, so that adjacent chunks share context and
 *       a fact split across a boundary is still retrievable from both sides.</li>
 * </ol>
 *
 * <p><b>Sizes are measured in tokens, not characters.</b> all-MiniLM-L6-v2 has a
 * 256 WordPiece token window and silently truncates anything longer, so a chunk
 * sized in characters can exceed the window and lose its tail from the vector
 * without any error. Splitting with the model's own tokenizer makes that
 * impossible.
 *
 * <p>Each chunk is prefixed with its document and section heading. That
 * breadcrumb is embedded along with the body, which measurably helps short
 * queries match chunks whose body never repeats the section's subject.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class UnstructuredChunkingService {

    /**
     * Tokens per chunk. Sits under the model's 256-token window with room for the
     * breadcrumb prefix; large enough to hold a complete guideline with its numbers.
     */
    @Value("${rag.chunking.max-segment-tokens:180}")
    private int maxSegmentTokens;

    /** ~20% overlap, the usual starting point for prose knowledge bases. */
    @Value("${rag.chunking.max-overlap-tokens:36}")
    private int maxOverlapTokens;

    /** Chunks shorter than this carry no retrievable information (stray headings, list bullets). */
    @Value("${rag.chunking.min-chunk-chars:80}")
    private int minChunkChars;

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final String DEFAULT_SECTION = "Overview";

    private final Tokenizer embeddingTokenizer;

    public List<TextSegment> loadAndChunkAllKnowledgeDocuments() {
        List<TextSegment> allSegments = new ArrayList<>();
        ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();

        try {
            Resource[] resources = resolver.getResources("classpath*:knowledge/**/*.*");
            log.info("Discovered {} candidate knowledge resources", resources.length);

            for (Resource resource : resources) {
                String filename = resource.getFilename();
                if (!resource.isReadable() || filename == null) {
                    continue;
                }
                if (!filename.endsWith(".md") && !filename.endsWith(".txt")) {
                    continue;
                }

                String category = determineCategory(resource, filename);

                try (InputStream is = resource.getInputStream()) {
                    String rawContent = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    List<TextSegment> segments = chunkUnstructuredText(rawContent, filename, category);
                    allSegments.addAll(segments);
                    log.info("Chunked '{}' [{}] into {} segments", filename, category, segments.size());
                } catch (Exception e) {
                    log.error("Failed to read knowledge file {}: {}", filename, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("Error discovering knowledge resources", e);
        }

        return allSegments;
    }

    public List<TextSegment> chunkUnstructuredText(String rawText, String sourceName, String category) {
        if (rawText == null || rawText.isBlank()) {
            return Collections.emptyList();
        }

        String normalisedCategory = category != null ? category.toUpperCase() : "GENERAL";
        String documentTitle = extractDocumentTitle(rawText, sourceName);
        List<Section> sections = splitIntoSections(rawText);

        DocumentSplitter splitter =
                DocumentSplitters.recursive(maxSegmentTokens, maxOverlapTokens, embeddingTokenizer);

        // Split every section first. total_chunks is only knowable once the whole
        // document is split, so metadata is attached in a second pass over the
        // collected texts rather than re-splitting.
        List<PendingChunk> pending = new ArrayList<>();
        for (Section section : sections) {
            if (section.body().isBlank()) {
                continue;
            }

            Document sectionDoc = Document.from(section.body(), Metadata.from("source", sourceName));
            for (TextSegment raw : splitter.split(sectionDoc)) {
                String body = raw.text().trim();
                if (body.length() < minChunkChars) {
                    continue;
                }
                pending.add(new PendingChunk(section.heading(),
                        buildContextualText(documentTitle, section.heading(), body)));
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
            meta.put("token_count", embeddingTokenizer.estimateTokenCountInText(chunk.text()));
            meta.put("content_hash", sha256(chunk.text()));

            enriched.add(TextSegment.from(chunk.text(), Metadata.from(meta)));
        }

        return enriched;
    }

    /**
     * Splits on markdown headings, keeping each heading with the body beneath it.
     * Content before the first heading is kept under a synthetic section rather
     * than discarded.
     */
    private List<Section> splitIntoSections(String rawText) {
        List<Section> sections = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        String currentHeading = DEFAULT_SECTION;

        for (String line : rawText.split("\\R")) {
            Matcher matcher = HEADING_PATTERN.matcher(line);
            if (matcher.matches()) {
                if (current.toString().isBlank() && sections.isEmpty()) {
                    // Leading heading: adopt it rather than emitting an empty section.
                    currentHeading = matcher.group(2).trim();
                    current.setLength(0);
                    continue;
                }
                sections.add(new Section(currentHeading, current.toString()));
                currentHeading = matcher.group(2).trim();
                current.setLength(0);
            } else {
                current.append(line).append('\n');
            }
        }
        sections.add(new Section(currentHeading, current.toString()));
        return sections;
    }

    /** The document's H1, falling back to a readable form of the filename. */
    private String extractDocumentTitle(String rawText, String sourceName) {
        for (String line : rawText.split("\\R")) {
            Matcher matcher = HEADING_PATTERN.matcher(line);
            if (matcher.matches() && matcher.group(1).length() == 1) {
                return matcher.group(2).trim();
            }
        }
        return sourceName.replaceAll("\\.(md|txt)$", "").replace('_', ' ').replace('-', ' ');
    }

    private String buildContextualText(String documentTitle, String section, String body) {
        return documentTitle + " > " + section + "\n" + body;
    }

    /**
     * Category comes from the directory directly under {@code knowledge/}, not from
     * a substring match on the absolute path. Matching the whole path meant any
     * developer whose checkout lived under a folder containing "diet" had every
     * document misclassified.
     */
    String determineCategory(Resource resource, String filename) {
        String path;
        try {
            path = resource.getURI().toString().replace('\\', '/');
        } catch (Exception e) {
            path = filename;
        }

        int marker = path.lastIndexOf("knowledge/");
        if (marker >= 0) {
            String relative = path.substring(marker + "knowledge/".length());
            int slash = relative.indexOf('/');
            if (slash > 0) {
                String folder = relative.substring(0, slash).toLowerCase();
                if (folder.contains("diet") || folder.contains("nutrition")) return "DIET";
                if (folder.contains("workout") || folder.contains("training")) return "WORKOUT";
                return folder.toUpperCase();
            }
        }

        String lower = filename.toLowerCase();
        if (lower.contains("diet") || lower.contains("nutrition")) return "DIET";
        if (lower.contains("workout") || lower.contains("strength") || lower.contains("running")) return "WORKOUT";
        return "GENERAL";
    }

    public List<ChunkDTO> convertToDTOs(List<TextSegment> segments) {
        List<ChunkDTO> dtos = new ArrayList<>(segments.size());
        for (int i = 0; i < segments.size(); i++) {
            TextSegment seg = segments.get(i);
            Metadata meta = seg.metadata();

            String source = metaString(meta, "source", "unknown");
            String category = metaString(meta, "category", "GENERAL");
            String section = metaString(meta, "section", DEFAULT_SECTION);
            int chunkIndex = metaInt(meta, "chunk_index", i);
            int totalChunks = metaInt(meta, "total_chunks", segments.size());

            Map<String, String> metaMap = new HashMap<>();
            if (meta != null) {
                meta.toMap().forEach((k, v) -> metaMap.put(k, String.valueOf(v)));
            }

            dtos.add(ChunkDTO.builder()
                    .id(category.toLowerCase() + "-"
                            + source.replaceAll("\\.(md|txt)$", "") + "-chunk-" + chunkIndex)
                    .category(category)
                    .source(source)
                    .document(metaString(meta, "document", source))
                    .section(section)
                    .content(seg.text())
                    .charLength(seg.text().length())
                    .tokenCount(metaInt(meta, "token_count", embeddingTokenizer.estimateTokenCountInText(seg.text())))
                    .chunkIndex(chunkIndex)
                    .totalChunks(totalChunks)
                    .metadata(metaMap)
                    .build());
        }
        return dtos;
    }

    private String metaString(Metadata meta, String key, String fallback) {
        if (meta == null) {
            return fallback;
        }
        String value = meta.getString(key);
        return value != null ? value : fallback;
    }

    private int metaInt(Metadata meta, String key, int fallback) {
        if (meta == null) {
            return fallback;
        }
        Integer value = meta.getInteger(key);
        return value != null ? value : fallback;
    }

    static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode());
        }
    }

    private record Section(String heading, String body) {
    }

    /** A split chunk awaiting the document-wide metadata (chunk_index, total_chunks). */
    private record PendingChunk(String section, String text) {
    }
}
