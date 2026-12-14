# syntax=docker/dockerfile:1.7
#
# One Dockerfile for every Java service. The build context is the repository root, because a
# service needs the parent POM and fitness-common, not just its own folder:
#
#   docker build --build-arg MODULE=userservice -t fitness/userservice .
#
# docker-compose passes MODULE for each service.

ARG MODULE

# ---------------------------------------------------------------- build stage
FROM eclipse-temurin:21-jdk AS build
ARG MODULE
WORKDIR /workspace

# POMs first: they change rarely, so this layer and the dependency download stay cached
# while only source files change.
COPY mvnw pom.xml ./
COPY .mvn/ .mvn/
COPY fitness-common/pom.xml fitness-common/
COPY eureka/pom.xml eureka/
COPY configserver/pom.xml configserver/
COPY gateway/pom.xml gateway/
COPY userservice/pom.xml userservice/
COPY activityservice/pom.xml activityservice/
COPY aiservice/pom.xml aiservice/
RUN chmod +x mvnw

COPY fitness-common/src fitness-common/src
COPY ${MODULE}/src ${MODULE}/src

# -pl MODULE -am: build this module and the modules it depends on (fitness-common), nothing else.
# The cache mount keeps ~/.m2 between builds without baking it into an image layer.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -q -pl ${MODULE} -am package -DskipTests \
 && cp ${MODULE}/target/${MODULE}-*.jar /workspace/app.jar

# -------------------------------------------------------------- runtime stage
# Debian-based, not Alpine: the AI service's ONNX runtime and HuggingFace tokenizer ship
# native libraries built against glibc, which Alpine (musl) does not have.
FROM eclipse-temurin:21-jre

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd --system spring \
 && useradd --system --gid spring --create-home spring

WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
# Never run as root inside the container.
USER spring

# Size the heap from the container's memory limit, not the host's.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
