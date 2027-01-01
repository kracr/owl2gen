# Builds the same owl2gen.jar as `./mvnw package -Papp` and runs it on a small Java image.
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY . .
RUN cd backend && ./mvnw -B -q package -Papp -DskipTests

FROM eclipse-temurin:17-jre
RUN useradd --create-home owl2gen
USER owl2gen
WORKDIR /home/owl2gen
COPY --from=build /src/backend/target/owl2gen.jar owl2gen.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "owl2gen.jar"]
