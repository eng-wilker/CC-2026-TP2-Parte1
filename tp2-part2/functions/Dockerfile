FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml host.json ./
COPY src ./src
COPY test ./test
RUN mvn -B -ntp clean package -DfunctionAppName=cc-tp2

FROM mcr.microsoft.com/azure-functions/java:4-java21
ENV AzureWebJobsScriptRoot=/home/site/wwwroot \
    AzureFunctionsJobHost__Logging__Console__IsEnabled=true \
    FUNCTIONS_WORKER_RUNTIME=java
COPY --from=build /src/target/azure-functions/cc-tp2/ /home/site/wwwroot/
EXPOSE 80
