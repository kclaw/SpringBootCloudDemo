# Generic image build for every service in this repository.
#
# Build from the repository root, for example:
#   docker build -f k8s/Dockerfile \
#     --build-arg MODULE=order-service --build-arg PORT=8083 \
#     -t springbootcloud/order-service:latest .
#
# The MODULE value must be one of: eureka-server, api-gateway,
# user-service, order-service, notification-service, delivery-service.

FROM maven:3.9-eclipse-temurin-17 AS build
ARG MODULE

WORKDIR /workspace
COPY ${MODULE}/pom.xml ./pom.xml
RUN mvn -B -q dependency:go-offline

COPY ${MODULE}/src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre-alpine AS runtime
ARG PORT=8080

RUN addgroup -S spring && adduser -S spring -G spring

WORKDIR /app
COPY --from=build /workspace/target/*.jar /app/app.jar

USER spring:spring
EXPOSE ${PORT}

# Let the JVM size itself from the container memory limit.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
