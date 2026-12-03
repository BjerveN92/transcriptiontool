# Backend – byggspec för Claude Code

> **Projekt:** Transkriberingsverktyg (desktop), Spring Boot-sidecar i Tauri
> **Stack:** Java 25 · Spring Boot 4.x · WebFlux · Jackson 3 · Maven
> **Bygger på:** `DESKTOP_TRANSKRIBERING_FLODE.md` v2.0 och `BACKEND_REFERENS.md` (namnen nedan ersätter referensens)
> **Datum:** 2026-11-30

---

## 0. Instruktioner till Claude Code

1. Projektet är redan skapat med Spring Initializr (Java 25, Maven). **Använd basepaketet därifrån.** Byt `se.transkribering` mot det överallt nedan.
2. Skapa **exakt** filerna i §3. Lägg inte till dependencies utöver §1.
3. **JSON-kontraktet** i §5 får inte ändras. Frontend är byggd mot det.
4. Bygg i ordningen i §8 och kör `./mvnw -q verify` efter varje steg.
5. Skriv korta kodkommentarer på svenska, bara där logiken inte är självklar.
6. Använd Jackson 3 (`tools.jackson.*`). Annotationerna ligger kvar i `com.fasterxml.jackson.annotation.*`.
7. Om en import i Boot 4 inte hittas, till exempel `WebServerInitializedEvent`, ta rätt paket från klasspathen. Gissa inte.

---

## 1. `pom.xml`

```xml
<properties>
  <java.version>25</java.version>
  <okhttp.bom.version>5.5.0</okhttp.bom.version>
</properties>

<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>com.squareup.okhttp3</groupId>
      <artifactId>okhttp-bom</artifactId>
      <version>${okhttp.bom.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependencies>
  <!-- Runtime -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webflux</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webclient</artifactId>   <!-- Boot 4: WebClient.Builder-autokonfig -->
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-validation</artifactId>
  </dependency>

  <!-- Compile-time -->
  <dependency>
    <groupId>org.projectlombok</groupId>
    <artifactId>lombok</artifactId>
    <optional>true</optional>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-configuration-processor</artifactId>
    <optional>true</optional>
  </dependency>

  <!-- Test -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webflux-test</artifactId>
    <scope>test</scope>
  </dependency>
  <dependency>
    <groupId>io.projectreactor</groupId>
    <artifactId>reactor-test</artifactId>
    <scope>test</scope>
  </dependency>
  <dependency>
    <groupId>com.squareup.okhttp3</groupId>
    <artifactId>mockwebserver3-junit5</artifactId>
    <scope>test</scope>
  </dependency>
</dependencies>
```

**Java 23+:** annotation processing sker inte automatiskt. Kontrollera att `maven-compiler-plugin` har detta (Initializr brukar generera det):

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <annotationProcessorPaths>
      <path>
        <groupId>org.projectlombok</groupId>
        <artifactId>lombok</artifactId>
      </path>
      <path>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-configuration-processor</artifactId>
      </path>
    </annotationProcessorPaths>
  </configuration>
</plugin>
```

**Extern binär:** `ffmpeg` (med `libopus`) i PATH eller via `FFMPEG_PATH`.

---

## 2. Flöde & namngivning

```
POST /api/pipeline (multipart: file)
  │
  ▼
TempFileService.save          FilePart → <tempDir>/<uuid>/input.<ext>   (streamas, ingen getBytes)
  │
  ▼
AudioPreprocessor.normalize   ffmpeg: mono · 16 kHz · Opus 24k · segment → seg_000.ogg, seg_001.ogg …
  │  concatMap (ett segment i taget, ordningen bevaras)
  ▼
TranscriberClient.transcribe  POST /audio/transcriptions (multipart)  → råtext per segment
  │  joining("\n")
  ▼
ProtocolWriterClient.write    POST /chat/completions (json_schema)    → TranscriptAnalysis
  │
  ▼  doFinally → TempFileService.deleteJob   (OK, fel OCH avbrott)
{ correctedText, summary[], actionItems[] }
```

| Begrepp | Namn i koden | Varför |
|---|---|---|
| ASR/STT-steget (Whisper) | `TranscriberClient`, config `openrouter.transcriber.*` | Modellen kan bytas, så namnet är inte låst till Whisper |
| LLM-protokollföraren | `ProtocolWriterClient`, config `openrouter.protocol-writer.*` | Den tar emot råtranskriptet och skriver protokollet |
| Request till LLM | `LLMRequest`, `LLMMessage` | Inga chatt-namn |
| Svarskuvert från LLM | `LLMResponse` | Rått OpenRouter-svar, innan JSON i `content` tolkas |
| Pipelinens output | `TranscriptAnalysis` | Samma fält som tidigare `AssistantOutput`. Kontraktet är oförändrat |
| STT-svar | `TranscriptionResponse` | `text` + `usage` |

---

## 3. Filträd

```
src/main/java/se/transkribering/
├─ TranscriptionApplication.java
├─ config/
│  ├─ OpenRouterProperties.java
│  ├─ FfmpegProperties.java
│  ├─ CorsProperties.java
│  ├─ WebClientConfig.java
│  ├─ CorsConfig.java
│  └─ PortAnnouncer.java
├─ controller/
│  └─ TranscriptionController.java
├─ service/
│  ├─ PipelineService.java
│  ├─ TempFileService.java
│  └─ AudioPreprocessor.java
├─ client/
│  ├─ TranscriberClient.java
│  ├─ ProtocolWriterClient.java
│  ├─ PromptRepository.java
│  └─ UpstreamErrors.java
├─ dto/
│  ├─ TranscriptAnalysis.java
│  ├─ ErrorResponse.java
│  ├─ stt/
│  │  └─ TranscriptionResponse.java
│  └─ llm/
│     ├─ LLMRequest.java
│     ├─ LLMMessage.java
│     ├─ LLMResponse.java
│     ├─ ResponseFormat.java
│     └─ ProviderPreferences.java
└─ exception/
   ├─ TranscriptionException.java
   ├─ UpstreamException.java
   └─ GlobalExceptionHandler.java

src/main/resources/
├─ application.yml
├─ prompts/system-prompt.txt
└─ schema/transcript-analysis.schema.json

src/test/java/se/transkribering/
├─ client/TranscriberClientTest.java
├─ client/ProtocolWriterClientTest.java
├─ service/AudioPreprocessorTest.java
├─ service/PipelineServiceTest.java
└─ controller/TranscriptionControllerTest.java

src/test/resources/
└─ application.properties
```

---

## 4. Konfiguration

### `src/main/resources/application.yml`

Modellerna och prompten styrs här eller med miljövariabler. Inget av det kräver en ny build.

```yaml
spring:
  application:
    name: transkribering-backend
  main:
    banner-mode: off                     # stdout läses av Tauri (PORT=…)
  webflux:
    multipart:
      max-disk-usage-per-part: 200MB
      max-in-memory-size: 256KB

server:
  address: 127.0.0.1                     # bara lokalt
  port: ${SERVER_PORT:0}                 # 0 = slumpad → PortAnnouncer

openrouter:
  base-url: https://openrouter.ai/api/v1
  api-key: ${OPENROUTER_API_KEY:}

  # ── Steg 1: transkriberare (ASR/STT) ─────────────────────────────
  transcriber:
    model: ${TRANSCRIBER_MODEL:openai/whisper-large-v3-turbo}
    language: ${TRANSCRIBER_LANGUAGE:}   # tom = auto-detect, annars ISO-639-1 (t.ex. sv)
    timeout: 120s                        # per segment
    max-retries: 2                       # bara 429/5xx

  # ── Steg 2: LLM-protokollföraren ─────────────────────────────────
  protocol-writer:
    model: ${PROTOCOL_WRITER_MODEL:openai/gpt-4o-mini}
    temperature: ${PROTOCOL_WRITER_TEMPERATURE:0.2}
    system-prompt: ${PROTOCOL_WRITER_PROMPT:classpath:prompts/system-prompt.txt}
    schema: classpath:schema/transcript-analysis.schema.json
    schema-name: transcript_analysis
    timeout: 180s                        # långa möten ger lång correctedText
    max-retries: 1

ffmpeg:
  path: ${FFMPEG_PATH:ffmpeg}
  sample-rate: 16000
  bitrate: 24k
  segment-length: 10m                    # 10 min Opus 24k ≈ 1,8 MB (gräns: 25 MB/fil)
  timeout: 15m
  temp-dir: ${java.io.tmpdir}/transkribering

cors:
  allowed-origins:
    - http://tauri.localhost             # Windows
    - tauri://localhost                  # macOS
    - http://localhost:5173              # Vite dev

logging:
  level:
    se.transkribering: DEBUG
```

**Styra modeller och prompt:**

```bash
# Byt modeller
TRANSCRIBER_MODEL=microsoft/mai-transcribe-2 \
PROTOCOL_WRITER_MODEL=<provider>/<modell> \
./mvnw spring-boot:run

# Redigera prompten utan att bygga om
PROTOCOL_WRITER_PROMPT=file:./prompts/system-prompt.txt ./mvnw spring-boot:run
```

### `src/test/resources/application.properties`

Laddas **utöver** main-yml:en, och `.properties` vinner över `.yml`.

```properties
openrouter.api-key=test-key
```

---

## 5. Resurser

### `prompts/system-prompt.txt`

```text
Du är expert på att rätta och analysera transkriberingar av ljud.
Du hör aldrig ljudet. Du ser bara texten, som kan innehålla hörfel.

UTDATASPRÅK: svenska.
Allt du skriver ska vara på svenska, oavsett transkriptionens språk. Översätt vid behov.

correctedText:
- Rätta hörfel och uppenbara felsägningar.
- Flera talare → dialogformat: "– " vid talarbyte, ny rad per talare,
  slå ihop sammanhängande tal från samma talare.
- En dominant talare → styckesformat.
- Bevara naturliga talmönster. Hitta aldrig på innehåll.

summary:
- Korta punkter, en mening per punkt.
- Ta med alla deltagare och deras roller om de framgår.
- Fånga dialogdynamiken: vem frågar, vem svarar, återkommande teman.

actionItems:
- Konkreta åtgärder: vem gör vad, och när om det nämns.
- Tom lista om inga åtgärder finns.

Svara endast med JSON enligt det angivna schemat.
```

### `schema/transcript-analysis.schema.json` (JSON-kontraktet, ändras inte)

```json
{
  "type": "object",
  "properties": {
    "correctedText": { "type": "string" },
    "summary":       { "type": "array", "items": { "type": "string" } },
    "actionItems":   { "type": "array", "items": { "type": "string" } }
  },
  "required": ["correctedText", "summary", "actionItems"],
  "additionalProperties": false
}
```

---

## 6. Kod

### 6.1 Root

```java
@SpringBootApplication
@ConfigurationPropertiesScan
public class TranscriptionApplication {
    public static void main(String[] args) {
        SpringApplication.run(TranscriptionApplication.class, args);
    }
}
```

### 6.2 `config/`

```java
@Validated
@ConfigurationProperties("openrouter")
public record OpenRouterProperties(
        @NotBlank String baseUrl,
        @NotBlank String apiKey,                 // saknas nyckel → appen startar inte
        @NotNull @Valid Transcriber transcriber,
        @NotNull @Valid ProtocolWriter protocolWriter
) {
    /** Steg 1: ASR/STT. */
    public record Transcriber(
            @NotBlank String model,
            String language,                     // tom = auto-detect
            @NotNull Duration timeout,
            @PositiveOrZero int maxRetries
    ) {}

    /** Steg 2: LLM-protokollföraren. */
    public record ProtocolWriter(
            @NotBlank String model,
            @DecimalMin("0.0") @DecimalMax("2.0") double temperature,
            @NotNull Resource systemPrompt,
            @NotNull Resource schema,
            @NotBlank String schemaName,
            @NotNull Duration timeout,
            @PositiveOrZero int maxRetries
    ) {}
}
```

```java
@Validated
@ConfigurationProperties("ffmpeg")
public record FfmpegProperties(
        @NotBlank String path,
        @Positive int sampleRate,
        @NotBlank String bitrate,
        @NotNull Duration segmentLength,
        @NotNull Duration timeout,
        @NotNull Path tempDir
) {}
```

```java
@ConfigurationProperties("cors")
public record CorsProperties(List<String> allowedOrigins) {}
```

```java
@Configuration
public class WebClientConfig {

    /** En WebClient för båda OpenRouter-anropen. */
    @Bean
    WebClient openRouterWebClient(WebClient.Builder builder, OpenRouterProperties props) {
        HttpClient http = HttpClient.create()
                .responseTimeout(Duration.ofMinutes(5));   // yttre skyddsnät; per-anrop-timeout sätts i klienterna
        return builder
                .baseUrl(props.baseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + props.apiKey())
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .clientConnector(new ReactorClientHttpConnector(http))
                .codecs(c -> c.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                .build();
    }
}
```

```java
@Configuration
@RequiredArgsConstructor
public class CorsConfig implements WebFluxConfigurer {

    private final CorsProperties cors;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(cors.allowedOrigins().toArray(String[]::new))
                .allowedMethods("POST", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }
}
```

```java
// Boot 4: WebServerInitializedEvent ligger i org.springframework.boot.web.server.context (verifiera)
@Component
public class PortAnnouncer implements ApplicationListener<WebServerInitializedEvent> {

    /** Tauri (Rust) läser sidecarens stdout och letar efter raden som börjar med "PORT=". */
    @Override
    public void onApplicationEvent(WebServerInitializedEvent event) {
        System.out.println("PORT=" + event.getWebServer().getPort());
        System.out.flush();
    }
}
```

### 6.3 `controller/`

```java
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TranscriptionController {

    private final PipelineService pipelineService;

    @PostMapping(value = "/pipeline",
                 consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
                 produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<TranscriptAnalysis> pipeline(@RequestPart("file") FilePart file) {
        return pipelineService.process(file);
    }
}
```

### 6.4 `service/`

```java
@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineService {

    private final TempFileService tempFiles;
    private final AudioPreprocessor preprocessor;
    private final TranscriberClient transcriber;
    private final ProtocolWriterClient protocolWriter;

    public Mono<TranscriptAnalysis> process(FilePart file) {
        return tempFiles.save(file)
                .flatMap(src -> preprocessor.normalize(src)
                        .doOnNext(segments -> log.info("{} segment att transkribera", segments.size()))
                        .flatMapMany(Flux::fromIterable)
                        .concatMap(transcriber::transcribe)          // ett i taget, ordningen bevaras
                        .filter(StringUtils::hasText)
                        .collect(Collectors.joining("\n"))
                        .filter(StringUtils::hasText)
                        .switchIfEmpty(Mono.error(() -> new TranscriptionException("Inget tal kunde transkriberas.")))
                        .doOnNext(raw -> log.debug("Råtranskript: {} tecken", raw.length()))
                        .flatMap(protocolWriter::write)
                        .doFinally(signal -> {                       // ON_COMPLETE, ON_ERROR, CANCEL
                            log.debug("Pipeline avslutad: {}", signal);
                            tempFiles.deleteJob(src);
                        }));
    }
}
```

```java
@Slf4j
@Service
@RequiredArgsConstructor
public class TempFileService {

    static final List<String> ALLOWED = List.of("mp3", "wav", "m4a", "ogg", "opus", "flac", "webm");

    private final FfmpegProperties props;

    /** Streamar uppladdningen till <tempDir>/<uuid>/input.<ext>. Filnamnet används bara för filändelsen. */
    public Mono<Path> save(FilePart file) {
        String ext = extensionOf(file.filename());
        if (!ALLOWED.contains(ext)) {
            return Mono.error(new TranscriptionException("Filtypen stöds inte: ." + ext + " (tillåtna: " + ALLOWED + ")"));
        }
        return Mono.fromCallable(() -> Files.createDirectories(root().resolve(UUID.randomUUID().toString())))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(jobDir -> {
                    Path target = jobDir.resolve("input." + ext);
                    return file.transferTo(target)
                            .then(Mono.fromCallable(() -> requireNonEmpty(target))
                                    .subscribeOn(Schedulers.boundedElastic()))
                            .onErrorResume(e -> {
                                deleteJob(target);
                                return Mono.error(e);
                            });
                });
    }

    /** Raderar hela jobbkatalogen (asynkront, blockerar inte Netty-tråden). */
    public void deleteJob(Path fileInJob) {
        Path jobDir = fileInJob.getParent();
        Schedulers.boundedElastic().schedule(() -> deleteRecursively(jobDir));
    }

    /** Rensar rester från krascher eller låsta filer (Windows) vid start. */
    @EventListener(ApplicationReadyEvent.class)
    public void cleanOrphans() {
        if (!Files.isDirectory(root())) return;
        try (Stream<Path> children = Files.list(root())) {
            children.forEach(this::deleteRecursively);
        } catch (IOException e) {
            log.warn("Kunde inte rensa {}: {}", root(), e.getMessage());
        }
    }

    static String extensionOf(String filename) {
        int dot = filename == null ? -1 : filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private Path root() {
        return props.tempDir().toAbsolutePath().normalize();
    }

    private Path requireNonEmpty(Path p) throws IOException {
        if (Files.size(p) == 0) throw new TranscriptionException("Filen är tom.");
        return p;
    }

    private void deleteRecursively(Path dir) {
        if (dir == null) return;
        Path abs = dir.toAbsolutePath().normalize();
        if (!abs.startsWith(root()) || abs.equals(root()) || !Files.exists(abs)) return;   // radera aldrig utanför tempDir
        try (Stream<Path> walk = Files.walk(abs)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); }
                catch (IOException e) { log.warn("Kunde inte radera {}: {}", p, e.getMessage()); }
            });
        } catch (IOException e) {
            log.warn("Kunde inte radera {}: {}", abs, e.getMessage());
        }
    }
}
```

```java
@Slf4j
@Service
@RequiredArgsConstructor
public class AudioPreprocessor {

    private static final Pattern SEGMENT = Pattern.compile("seg_\\d{3}\\.ogg");

    private final FfmpegProperties props;

    /**
     * Transkodar till mono · 16 kHz · Opus och segmenterar i samma ffmpeg-körning.
     * Korta filer ger ett segment, så flödet är alltid detsamma.
     */
    public Mono<List<Path>> normalize(Path src) {
        Path jobDir = src.getParent();
        List<String> cmd = command(src, jobDir);
        AtomicReference<Process> process = new AtomicReference<>();

        return Mono.fromCallable(() -> run(cmd, process))
                .subscribeOn(Schedulers.boundedElastic())
                .doOnCancel(() -> kill(process))             // före timeout: timeout avbryter uppströms → kill
                .timeout(props.timeout())
                .onErrorMap(TimeoutException.class,
                        e -> new TranscriptionException("ffmpeg tog längre än " + props.timeout().toMinutes() + " min."))
                .then(Mono.fromCallable(() -> listSegments(jobDir)).subscribeOn(Schedulers.boundedElastic()));
    }

    List<String> command(Path src, Path jobDir) {
        return List.of(
                props.path(), "-hide_banner", "-nostdin", "-y",
                "-i", src.toString(),
                "-vn",                                        // webm kan innehålla video
                "-ac", "1",
                "-ar", String.valueOf(props.sampleRate()),
                "-c:a", "libopus", "-b:a", props.bitrate(), "-application", "voip",
                "-f", "segment",
                "-segment_time", String.valueOf(props.segmentLength().toSeconds()),
                "-segment_format", "ogg",
                "-reset_timestamps", "1",
                jobDir.resolve("seg_%03d.ogg").toString());
    }

    private int run(List<String> cmd, AtomicReference<Process> ref) throws IOException, InterruptedException {
        log.debug("ffmpeg: {}", String.join(" ", cmd));
        Process p;
        try {
            p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new IllegalStateException("Kunde inte starta ffmpeg (" + props.path() + "). Sätt FFMPEG_PATH.", e);
        }
        ref.set(p);
        String output;
        try (InputStream in = p.getInputStream()) {
            output = new String(in.readAllBytes(), StandardCharsets.UTF_8);   // dränera, annars kan ffmpeg blockera
        }
        int exit = p.waitFor();
        if (exit != 0) {
            throw new TranscriptionException("ffmpeg kunde inte läsa ljudfilen (exit " + exit + "): " + tail(output, 400));
        }
        return exit;
    }

    private List<Path> listSegments(Path jobDir) throws IOException {
        try (Stream<Path> files = Files.list(jobDir)) {
            List<Path> segments = files
                    .filter(p -> SEGMENT.matcher(p.getFileName().toString()).matches())
                    .sorted()
                    .toList();
            if (segments.isEmpty()) throw new TranscriptionException("Inget ljud hittades i filen.");
            return segments;
        }
    }

    private static void kill(AtomicReference<Process> ref) {
        Process p = ref.get();
        if (p != null && p.isAlive()) p.destroyForcibly();
    }

    private static String tail(String s, int max) {
        String t = s.strip();
        return t.length() <= max ? t : "…" + t.substring(t.length() - max);
    }
}
```

### 6.5 `client/`

```java
/** Gemensam felhantering och retry för OpenRouter-anrop. */
final class UpstreamErrors {

    private UpstreamErrors() {}

    static Function<ClientResponse, Mono<? extends Throwable>> toException(String service) {
        return response -> response.bodyToMono(String.class)
                .defaultIfEmpty("")
                .map(body -> new UpstreamException(service, response.statusCode().value(), truncate(body, 500)));
    }

    /** Backoff 1 s, 2 s … bara för 429/5xx. Timeout och 4xx görs inte om. */
    static Retry retrySpec(int maxRetries) {
        return Retry.backoff(maxRetries, Duration.ofSeconds(1))
                .filter(e -> e instanceof UpstreamException u && u.isRetryable())
                .onRetryExhaustedThrow((spec, signal) -> signal.failure());
    }

    static Throwable mapTransportErrors(String service, Duration timeout, Throwable e) {
        return switch (e) {
            case TimeoutException t -> new UpstreamException(service, null, "Timeout efter " + timeout.toSeconds() + " s");
            case WebClientRequestException r -> new UpstreamException(service, null, "Nätverksfel: " + r.getMessage());
            default -> e;
        };
    }

    static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
```

```java
@Slf4j
@Component
public class TranscriberClient {

    private static final String SERVICE = "STT";
    private static final MediaType AUDIO_OGG = MediaType.parseMediaType("audio/ogg");

    private final WebClient webClient;
    private final OpenRouterProperties.Transcriber cfg;

    public TranscriberClient(WebClient openRouterWebClient, OpenRouterProperties props) {
        this.webClient = openRouterWebClient;
        this.cfg = props.transcriber();
        log.info("Transkriberare: model={}, language={}", cfg.model(),
                StringUtils.hasText(cfg.language()) ? cfg.language() : "auto");
    }

    /** Ett segment → råtext. Multipart (max 25 MB/fil hos OpenRouter). Formatet tas från filändelsen .ogg. */
    public Mono<String> transcribe(Path segment) {
        return Mono.defer(() -> webClient.post()
                        .uri("/audio/transcriptions")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .body(BodyInserters.fromMultipartData(multipart(segment)))
                        .retrieve()
                        .onStatus(HttpStatusCode::isError, UpstreamErrors.toException(SERVICE))
                        .bodyToMono(TranscriptionResponse.class))
                .timeout(cfg.timeout())
                .retryWhen(UpstreamErrors.retrySpec(cfg.maxRetries()))
                .onErrorMap(e -> UpstreamErrors.mapTransportErrors(SERVICE, cfg.timeout(), e))
                .doOnNext(r -> logUsage(segment, r))
                .map(r -> r.text() == null ? "" : r.text().strip());
    }

    private MultiValueMap<String, HttpEntity<?>> multipart(Path segment) {
        MultipartBodyBuilder body = new MultipartBodyBuilder();
        body.part("model", cfg.model());
        body.part("file", new FileSystemResource(segment))
                .filename(segment.getFileName().toString())
                .contentType(AUDIO_OGG);
        if (StringUtils.hasText(cfg.language())) {
            body.part("language", cfg.language());
        }
        return body.build();
    }

    private void logUsage(Path segment, TranscriptionResponse r) {
        if (r.usage() != null) {
            log.debug("STT {}: {} s ljud, kostnad ${}", segment.getFileName(),
                    r.usage().seconds(), r.usage().cost());
        }
    }
}
```

```java
@Slf4j
@Component
public class ProtocolWriterClient {

    private static final String SERVICE = "LLM";

    private final WebClient webClient;
    private final OpenRouterProperties.ProtocolWriter cfg;
    private final PromptRepository prompts;
    private final JsonMapper jsonMapper;

    public ProtocolWriterClient(WebClient openRouterWebClient, OpenRouterProperties props,
                                PromptRepository prompts, JsonMapper jsonMapper) {
        this.webClient = openRouterWebClient;
        this.cfg = props.protocolWriter();
        this.prompts = prompts;
        this.jsonMapper = jsonMapper;
    }

    /** Råtranskript → strukturerat protokoll enligt JSON-schemat. */
    public Mono<TranscriptAnalysis> write(String rawTranscript) {
        LLMRequest request = new LLMRequest(
                cfg.model(),
                cfg.temperature(),
                List.of(LLMMessage.system(prompts.systemPrompt()), LLMMessage.user(rawTranscript)),
                ResponseFormat.strictJsonSchema(cfg.schemaName(), prompts.analysisSchema()),
                new ProviderPreferences(true));            // bara providers som stöder response_format

        return Mono.defer(() -> webClient.post()
                        .uri("/chat/completions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(request)
                        .retrieve()
                        .onStatus(HttpStatusCode::isError, UpstreamErrors.toException(SERVICE))
                        .bodyToMono(LLMResponse.class))
                .timeout(cfg.timeout())
                .retryWhen(UpstreamErrors.retrySpec(cfg.maxRetries()))
                .onErrorMap(e -> UpstreamErrors.mapTransportErrors(SERVICE, cfg.timeout(), e))
                .map(this::toAnalysis);
    }

    TranscriptAnalysis toAnalysis(LLMResponse response) {
        if (response.choices() == null || response.choices().isEmpty()) {
            throw new UpstreamException(SERVICE, null, "Svaret saknar choices.");
        }
        LLMResponse.Choice choice = response.choices().getFirst();
        if ("length".equals(choice.finishReason())) {
            throw new UpstreamException(SERVICE, null,
                    "Svaret trunkerades (finish_reason=length). Välj en modell med större output-gräns.");
        }
        String content = choice.message() == null ? null : choice.message().content();
        if (!StringUtils.hasText(content)) {
            throw new UpstreamException(SERVICE, null, "Tomt svar från modellen.");
        }
        if (response.usage() != null) {
            log.debug("LLM {}: {} in / {} ut tokens, kostnad ${}", response.model(),
                    response.usage().promptTokens(), response.usage().completionTokens(), response.usage().cost());
        }
        try {
            TranscriptAnalysis a = jsonMapper.readValue(stripCodeFence(content), TranscriptAnalysis.class);
            return new TranscriptAnalysis(
                    Objects.requireNonNullElse(a.correctedText(), ""),
                    Objects.requireNonNullElse(a.summary(), List.of()),
                    Objects.requireNonNullElse(a.actionItems(), List.of()));
        } catch (JacksonException e) {
            throw new UpstreamException(SERVICE, null, "Ogiltig JSON från modellen: " + e.getOriginalMessage());
        }
    }

    /** Skydd mot modeller som ändå svarar med ```json … ```. */
    static String stripCodeFence(String s) {
        String t = s.strip();
        if (!t.startsWith("```")) return t;
        int firstNewline = t.indexOf('\n');
        int lastFence = t.lastIndexOf("```");
        return (firstNewline > 0 && lastFence > firstNewline) ? t.substring(firstNewline + 1, lastFence).strip() : t;
    }
}
```

```java
@Slf4j
@Component
public class PromptRepository {

    private final String systemPrompt;
    private final JsonNode analysisSchema;

    /** Läser prompt och schema en gång vid start. Fel → appen startar inte. */
    public PromptRepository(OpenRouterProperties props, JsonMapper jsonMapper) throws IOException {
        var cfg = props.protocolWriter();
        this.systemPrompt = cfg.systemPrompt().getContentAsString(StandardCharsets.UTF_8).strip();
        if (systemPrompt.isEmpty()) {
            throw new IllegalStateException("Systemprompten är tom: " + cfg.systemPrompt().getDescription());
        }
        try (InputStream in = cfg.schema().getInputStream()) {
            this.analysisSchema = jsonMapper.readTree(in);
        }
        log.info("Protokollförare: model={}, temperature={}, prompt={} ({} tecken)",
                cfg.model(), cfg.temperature(), cfg.systemPrompt().getDescription(), systemPrompt.length());
    }

    public String systemPrompt() { return systemPrompt; }

    public JsonNode analysisSchema() { return analysisSchema; }
}
```

### 6.6 `dto/`

```java
// dto/TranscriptAnalysis.java — JSON-kontraktet mot frontend
public record TranscriptAnalysis(String correctedText, List<String> summary, List<String> actionItems) {}
```

```java
// dto/ErrorResponse.java
public record ErrorResponse(Instant timestamp, int status, String error, String message) {
    public static ErrorResponse of(HttpStatus status, String message) {
        return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message);
    }
}
```

```java
// dto/stt/TranscriptionResponse.java
@JsonIgnoreProperties(ignoreUnknown = true)
public record TranscriptionResponse(String text, Usage usage) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(Double seconds, Double cost) {}
}
```

```java
// dto/llm/LLMRequest.java
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LLMRequest(
        String model,
        double temperature,
        List<LLMMessage> messages,
        @JsonProperty("response_format") ResponseFormat responseFormat,
        ProviderPreferences provider
) {}
```

```java
// dto/llm/LLMMessage.java — "role" är OpenRouters fältnamn: system = instruktion, user = indata
@JsonIgnoreProperties(ignoreUnknown = true)
public record LLMMessage(String role, String content) {
    public static LLMMessage system(String content) { return new LLMMessage("system", content); }
    public static LLMMessage user(String content)   { return new LLMMessage("user", content); }
}
```

```java
// dto/llm/ResponseFormat.java
public record ResponseFormat(String type, @JsonProperty("json_schema") JsonSchema jsonSchema) {

    public record JsonSchema(String name, boolean strict, JsonNode schema) {}

    public static ResponseFormat strictJsonSchema(String name, JsonNode schema) {
        return new ResponseFormat("json_schema", new JsonSchema(name, true, schema));
    }
}
```

```java
// dto/llm/ProviderPreferences.java
public record ProviderPreferences(@JsonProperty("require_parameters") boolean requireParameters) {}
```

```java
// dto/llm/LLMResponse.java — kuvertet från /chat/completions
@JsonIgnoreProperties(ignoreUnknown = true)
public record LLMResponse(String model, List<Choice> choices, Usage usage) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(LLMMessage message, @JsonProperty("finish_reason") String finishReason) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(@JsonProperty("prompt_tokens") Integer promptTokens,
                        @JsonProperty("completion_tokens") Integer completionTokens,
                        Double cost) {}
}
```

### 6.7 `exception/`

```java
/** 400: användarens fil går inte att behandla. */
public class TranscriptionException extends RuntimeException {
    public TranscriptionException(String message) { super(message); }
}
```

```java
/** 502: OpenRouter svarade med fel, timeout eller ogiltig JSON. */
@Getter
public class UpstreamException extends RuntimeException {

    private final String service;     // "STT" | "LLM"
    private final Integer status;     // null = inget HTTP-svar

    public UpstreamException(String service, Integer status, String detail) {
        super(service + (status != null ? " svarade " + status : " fel") + ": " + detail);
        this.service = service;
        this.status = status;
    }

    public boolean isRetryable() {
        return status != null && (status == 429 || status >= 500);
    }
}
```

```java
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(TranscriptionException.class)
    ResponseEntity<ErrorResponse> badRequest(TranscriptionException e) {
        return build(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(UpstreamException.class)
    ResponseEntity<ErrorResponse> upstream(UpstreamException e) {
        log.warn(e.getMessage());
        return build(HttpStatus.BAD_GATEWAY, e.getMessage());
    }

    @ExceptionHandler(DataBufferLimitException.class)
    ResponseEntity<ErrorResponse> tooLarge(DataBufferLimitException e) {
        return build(HttpStatus.CONTENT_TOO_LARGE, "Filen är för stor (max 200 MB).");
    }

    /** Multipart-fel, t.ex. saknad del "file" eller överskriden diskgräns (wrappad). */
    @ExceptionHandler(ServerWebInputException.class)
    ResponseEntity<ErrorResponse> input(ServerWebInputException e) {
        if (NestedExceptionUtils.getMostSpecificCause(e) instanceof DataBufferLimitException) {
            return build(HttpStatus.CONTENT_TOO_LARGE, "Filen är för stor (max 200 MB).");
        }
        return build(HttpStatus.BAD_REQUEST, e.getReason());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception e) {
        log.error("Oväntat fel", e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());   // lokal app: visa orsaken
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message));
    }
}
```

> Om `HttpStatus.CONTENT_TOO_LARGE` inte finns i Spring Framework-versionen, använd `PAYLOAD_TOO_LARGE`.

---

## 7. Tester

| Test | Verktyg | Ska verifiera |
|---|---|---|
| `TranscriberClientTest` | `MockWebServer` (`@StartStop`) + `StepVerifier` | Path `/audio/transcriptions` · `Authorization: Bearer test-key` · multipart innehåller `name="model"` och `filename="seg_000.ogg"` · `language` saknas när config är tom · 429 → 200 ger lyckat svar och 2 requests · 500 ×3 ger `UpstreamException` · 400 görs inte om (1 request) |
| `ProtocolWriterClientTest` | `MockWebServer` | Body innehåller `"response_format"`, `"strict":true` och `"require_parameters":true` · `content` med JSON-sträng → `TranscriptAnalysis` · `content` i ```json-fence tolkas · ogiltig JSON → `UpstreamException` · `finish_reason: "length"` → `UpstreamException` |
| `AudioPreprocessorTest` | ffmpeg i PATH, `@TempDir` | Skapa testljud med `ffmpeg -f lavfi -i sine=frequency=440:duration=10 input.wav` · `segmentLength=10m` → 1 segment · `segmentLength=4s` → 3 segment i ordning · trasig fil → `TranscriptionException`. Använd `Assumptions.assumeTrue(ffmpegFinns())` så att testet hoppas över utan ffmpeg |
| `PipelineServiceTest` | Mockito + `StepVerifier` | Segment 1 svarar *långsammare* än segment 2, men texten blir ändå `"ett\ntvå"` · `deleteJob` anropas vid OK, vid fel och vid **cancel** (`thenCancel()`) · tom transkribering → `TranscriptionException` och protokollföraren anropas inte |
| `TranscriptionControllerTest` | `@WebFluxTest(TranscriptionController.class)` + `@Import(GlobalExceptionHandler.class)` + `@MockitoBean PipelineService` | Multipart in → 200 och JSON-fälten · `UpstreamException` → 502 med `ErrorResponse` · `TranscriptionException` → 400 · saknad `file` → 400 |

**Konfiguration i testerna**

- Bygg `OpenRouterProperties`/`FfmpegProperties` manuellt i klienttesterna med `baseUrl = server.url("/").toString()`, och skapa WebClient via `WebClient.builder()`.
- Boot 4: använd `@MockitoBean` (`@MockBean` är borttaget).
- Om `@WebFluxTest` klagar på `CorsConfig`/`CorsProperties`: lägg till `@EnableConfigurationProperties(CorsProperties.class)` eller exkludera `CorsConfig` från slicen.

---

## 8. Byggordning

| Steg | Filer | Klart när |
|---|---|---|
| 1 | pom, `Application`, alla `*Properties`, `WebClientConfig`, `UpstreamErrors`, `UpstreamException`, `TranscriptionResponse`, `TranscriberClient` + test | `TranscriberClientTest` grönt |
| 2 | resurser, `PromptRepository`, `dto/llm/*`, `TranscriptAnalysis`, `ProtocolWriterClient` + test | `ProtocolWriterClientTest` grönt |
| 3 | `TempFileService`, `AudioPreprocessor` + test | `AudioPreprocessorTest` grönt |
| 4 | `PipelineService`, `TranscriptionController` + tester | `PipelineServiceTest` och `TranscriptionControllerTest` gröna |
| 5 | `TranscriptionException`, `ErrorResponse`, `GlobalExceptionHandler` | 400/413/502/500 enligt tabellen i §6.7 |
| 6 | `CorsConfig`, `PortAnnouncer` | `PORT=<n>` skrivs på stdout vid start |

---

## 9. Manuell acceptans

```bash
# bash
export OPENROUTER_API_KEY=sk-or-...
SERVER_PORT=8080 ./mvnw spring-boot:run
curl -F "file=@mote.m4a" http://127.0.0.1:8080/api/pipeline
```

```powershell
# PowerShell
$env:OPENROUTER_API_KEY="sk-or-..."; $env:SERVER_PORT="8080"; ./mvnw spring-boot:run
curl.exe -F "file=@mote.m4a" http://127.0.0.1:8080/api/pipeline
```

- [ ] Kort fil (< 1 min) → 200 med `correctedText`, `summary` och `actionItems`.
- [ ] Fil på över 10 min → flera segment i loggen och sammanhängande text.
- [ ] `curl` avbryts med Ctrl+C mitt i → loggen visar `Pipeline avslutad: CANCEL` och jobbkatalogen raderas.
- [ ] Fel filtyp (`.txt`) → 400. Ogiltig nyckel → 502.
- [ ] Loggen vid start visar vilka modeller som används och vilken promptfil som är laddad.

---

## 10. Verifierat & öppna punkter

**Verifierat mot OpenRouter-dokumentationen (2026-11-30)**

- `/audio/transcriptions` tar emot `multipart/form-data` (`file`, `model`, `language`). Max 25 MB per fil, och formatet tas från filändelsen.
- Svaret är `{ text, usage: { seconds, cost, … } }`. `verbose_json` ger `segments`/`duration` (F8).
- Det finns **inget `prompt`-fält**. Vokabulär (F2) skickas i stället som `keyterms[]`, men det stöds bara av vissa providers.

**Öppet**

- [ ] Att vald STT-provider accepterar `ogg`/Opus. Annars: byt till `-c:a libmp3lame -b:a 32k` och `seg_%03d.mp3` (samt `AUDIO_OGG` → `audio/mpeg`).
- [ ] Output-gräns för långa möten: `correctedText` för 1 h möte kan bli ~15k tokens. Vid `finish_reason=length` behövs en modell med större output.
- [ ] Vilket undantag WebFlux faktiskt kastar när `max-disk-usage-per-part` överskrids (test med fil > 200 MB).
- [ ] GDPR: `provider.data_collection: "deny"` / `zdr` innan riktiga möten körs.
