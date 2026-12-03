[English](README.md) | **Svenska**
![Sverige](https://flagcdn.com/w40/se.png)

# transcriptiontool-backend

Backend för ett skrivbordsbaserat transkriberingsverktyg, främst avsett för möten.
Tjänsten körs lokalt som en medföljande tjänst (sidecar) i en Tauri-applikation. Den tar emot en ljudfil,
transkriberar den med en ASR-modell och bearbetar texten med en språkmodell.
Båda modellerna nås via OpenRouter.

## Flöde

1. Ljudfilen tas emot.
2. Ljudet normaliseras och segmenteras med ffmpeg.
3. Segmenten transkriberas i ordning.
4. Språkmodellen rättar och sammanfattar texten.
5. Resultatet returneras som JSON och temporära filer raderas.

## API

`POST /api/pipeline` (`multipart/form-data`, fält: `file`)

```json
{
  "correctedText": "string",
  "summary": ["string"],
  "actionItems": ["string"]
}
```

Format som stöds: mp3, wav, m4a, ogg, opus, flac och webm (högst 200 MB).

## Teknik

- Java 25
- Spring Boot 4 med WebFlux
- Maven
- ffmpeg
- OpenRouter API

## Kom igång

Kräver Java 25, ffmpeg och en API-nyckel från OpenRouter.

```powershell
$env:OPENROUTER_API_KEY="<din-nyckel>"
$env:SERVER_PORT="8080"
./mvnw spring-boot:run
```

## Status

Under utveckling.
