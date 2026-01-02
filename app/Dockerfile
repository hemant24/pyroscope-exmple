FROM maven:3.9-eclipse-temurin-17 AS builder

WORKDIR /workspace

COPY pom.xml .
RUN mvn -q -e -DskipTests dependency:go-offline || true

COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:17-jdk

RUN mkdir -p /otel

ENV OTEL_AGENT_VERSION=1.40.0
ENV PYROSCOPE_JAR=/pyroscope/pyroscope.jar

WORKDIR /app

COPY --from=builder /workspace/target/memory-lab-0.0.1-SNAPSHOT.jar app.jar

ENV JAVA_TOOL_OPTIONS="-javaagent:${PYROSCOPE_JAR}"
ENV PYROSCOPE_APPLICATION_NAME="my.java.app"
ENV PYROSCOPE_SERVER_ADDRESS="http://pyroscope:4040"

EXPOSE 8080

ENTRYPOINT ["java","-jar","/app/app.jar"]
