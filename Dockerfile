# The whole app in one image: a Java server that also delivers its page.
# Azure builds it, and so does "docker build ." on any computer. All base images come from Microsoft, so no other registry can say no.

FROM mcr.microsoft.com/azurelinux/base/nodejs:24 AS page
WORKDIR /build
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build

FROM mcr.microsoft.com/openjdk/jdk:21-azurelinux AS app
WORKDIR /build
# Maven wants to see all modules, but the tests do not get into the image.
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY app/pom.xml app/
COPY tests/app/pom.xml tests/app/
# Before the code, because the libraries change far less often. With "sh", because files from Windows are not executable.
RUN sh ./mvnw -q -B -pl app dependency:go-offline
COPY app/src app/src
COPY --from=page /build/dist web/dist
RUN sh ./mvnw -q -B -pl app package
RUN java -Djarmode=tools -jar app/target/kids-gptlive-exec.jar extract --destination extracted

FROM mcr.microsoft.com/openjdk/jdk:21-azurelinux
# Letters are drawn with Java2D, which looks for fonts.
RUN tdnf install -y fontconfig dejavu-sans-fonts && tdnf clean all
WORKDIR /app
# The libraries first, because they rarely change. An empty folder must not be copied here: the builder in Azure would fail.
COPY --from=app /build/extracted/lib/ lib/
COPY --from=app /build/extracted/kids-gptlive-exec.jar ./
RUN mkdir /data && chown 10001:10001 /data
# The Copilot SDK unpacks its runtime into the home directory.
ENV HOME=/tmp \
    TZ=Europe/Berlin \
    ASSIST_DATA_DIR=/data \
    SERVER_ADDRESS=0.0.0.0 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -Djava.awt.headless=true"
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "kids-gptlive-exec.jar"]
