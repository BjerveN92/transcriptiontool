**English** | [Svenska](README.sv.md)
![Storbritannien](https://flagcdn.com/w40/gb.png)

# transcriptiontool-backend

Backend for a desktop transcription tool, primarily intended for meetings.
The service runs locally as a bundled service (sidecar) in a Tauri application. It receives an audio file,
transcribes it with an ASR model and processes the text with a language model.
Both models are accessed through OpenRouter.

## Flow

1. The audio file is received.
2. The audio is normalized and segmented with ffmpeg.
3. The segments are transcribed in order.
4. The language model corrects and summarizes the text.
5. The result is returned as JSON and temporary files are deleted.

## API

`POST /api/pipeline` (`multipart/form-data`, field: `file`)

```json
{
  "correctedText": "string",
  "summary": ["string"],
  "actionItems": ["string"]
}
```

Supported formats: mp3, wav, m4a, ogg, opus, flac and webm (max 200 MB).

## Tech stack

- Java 25
- Spring Boot 4 with WebFlux
- Maven
- ffmpeg
- OpenRouter API

## Getting started

Requires Java 25, ffmpeg and an API key from OpenRouter.

```powershell
$env:OPENROUTER_API_KEY="<your-key>"
$env:SERVER_PORT="8080"
./mvnw spring-boot:run
```

## Status

Under development.
