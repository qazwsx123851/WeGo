# ============================================================
# Stage 1: Build
# Eclipse Temurin JDK 17 on Alpine (discarded after build)
# ============================================================
FROM eclipse-temurin:17-jdk-alpine AS build

RUN apk add --no-cache bash gcompat

WORKDIR /app

# -- Layer cache: Maven wrapper --
COPY .mvn/ .mvn/
COPY mvnw ./
RUN chmod +x mvnw

# -- Layer cache: Maven dependencies --
COPY pom.xml ./
RUN ./mvnw dependency:resolve dependency:resolve-plugins -B -q

# -- Copy source and build --
# The CSS and JS bundles are committed (static/css/styles.css, static/js/dist/) and CI
# fails when they are stale, so the image does not build them again: no Node, and no
# Tailwind native binary to find for Alpine.
COPY src/ src/
RUN ./mvnw package -DskipTests -Dskip.frontend=true -B -q

# -- Extract layered JAR --
# The layout Spring Boot recommends: the libraries in lib/, and an application.jar that holds
# the application's classes and names the libraries in its manifest.
RUN cp target/wego-1.0.0-SNAPSHOT.jar application.jar \
    && java -Djarmode=tools -jar application.jar extract --layers \
    --destination /app/extracted

# ============================================================
# Stage 2: Runtime
# Eclipse Temurin JRE 17 on Alpine (~130MB base)
# ============================================================
FROM eclipse-temurin:17-jre-alpine AS runtime

RUN addgroup -S wego && adduser -S wego -G wego

WORKDIR /app

# -- Copy layered JAR (least → most frequently changed) --
COPY --from=build /app/extracted/dependencies/ ./
COPY --from=build /app/extracted/spring-boot-loader/ ./
COPY --from=build /app/extracted/snapshot-dependencies/ ./
COPY --from=build /app/extracted/application/ ./

RUN chown -R wego:wego /app
USER wego

EXPOSE 8080

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:InitialRAMPercentage=50.0 -Djava.security.egd=file:/dev/./urandom -Duser.timezone=Asia/Taipei -Dspring.profiles.active=prod"

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar application.jar"]
