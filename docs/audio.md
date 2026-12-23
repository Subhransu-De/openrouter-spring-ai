# Speech and transcription

`OpenRouterAudioSpeechModel` implements Spring AI's `TextToSpeechModel`, with streaming, and `OpenRouterAudioTranscriptionModel` implements `TranscriptionModel`. Both are opt-in: set `spring.ai.model.audio.speech=openrouter` and `spring.ai.model.audio.transcription=openrouter`. For audio in a chat reply, see [Audio output](chat.md#audio-output).

The examples use an injected `TextToSpeechModel speechModel` and `TranscriptionModel transcriptionModel`.

## Text-to-speech

Raw PCM by default; set the format to mp3 for a playable file.

```java
byte[] audio = speechModel.call("Your car is ready for pickup.");
```

## Speech options

Choose the voice and the format for one request.

```java
byte[] mp3 =
    speechModel
        .call(
            new TextToSpeechPrompt(
                "Your car is ready for pickup.",
                OpenRouterAudioSpeechOptions.builder().voice("af_heart").format("mp3").build()))
        .getResult()
        .getOutput();
```

## Speech streaming

Chunks arrive in order; keep the audio only when the stream completes.

```java
Flux<byte[]> chunks = speechModel.stream("Your car is ready for pickup.");
```

## Voice cloning

Speak in the voice of a clip. Only some models support it.

```java
MediaPart clip =
    MediaPart.of(new Media(MimeTypeUtils.parseMimeType("audio/wav"), new FileSystemResource("voice.wav")));
byte[] audio =
    speechModel
        .call(
            new TextToSpeechPrompt(
                "Your car is ready for pickup.",
                OpenRouterAudioSpeechOptions.builder()
                    .inputReferences(List.of(clip, TextPart.of("The words spoken in the clip.")))
                    .build()))
        .getResult()
        .getOutput();
```

The clip can also be an HTTP(S) URL. A voice or references on a request replace both defaults, because some models reject a request that has both.

## Timings, download links and tracks

Spring AI's `Speech` holds only the audio, so use an injected `OpenRouterApi` when the answer is more than that.

```java
SpeechRequest request =
    SpeechRequest.builder()
        .model("elevenlabs/eleven-v4")
        .input("Your car is ready for pickup.")
        .voice("george")
        .outputDelivery("url")
        .timestampGranularities(List.of("word"))
        .build();
SpeechResponse response = openRouterApi.speechResponse(request);
String url = response.url(); // null when OpenRouter sent response.audio() as base64
List<SpeechResponse.Timing> words = response.words();
```

`separateTracks(true)` splits the one clip in `inputReferences` into `response.tracks()`; leave out `voice` and the timings. `streamFormat("sse")` with `openRouterApi.speechEvents(request)` streams the audio and the timings as events; leave out `outputDelivery`. Timed audio and tracks are MP3 unless you set `responseFormat`.

## Transcription

The format comes from the file extension.

```java
String text = transcriptionModel.transcribe(new FileSystemResource("inspection-note.wav"));
```

## Transcription with word timestamps

Verbose output adds the duration, segments and words. Only some providers support it.

```java
AudioTranscriptionResponse response =
    transcriptionModel.call(
        new AudioTranscriptionPrompt(
            new FileSystemResource("inspection-note.mp3"),
            OpenRouterAudioTranscriptionOptions.builder()
                .responseFormat(OpenRouterTranscriptionFormat.VERBOSE_JSON)
                .timestampGranularities(List.of(OpenRouterTimestampGranularity.WORD))
                .build()));
OpenRouterTranscriptionMetadata metadata = OpenRouterTranscriptionMetadata.from(response.getResult());
Double seconds = metadata.duration();
List<OpenRouterTranscriptionMetadata.Word> words = metadata.words();
```

## Good to know

- **Provider routing:** `provider` takes `order`, `ignore`, `allowFallbacks` and `dataCollection`, and `providerExtraBody` takes `only`, `zdr` and `options`. The audio endpoints have no `requireParameters`, `quantizations` or `sort`, so a request that sets one fails.
- **Transcription context:** `prompt` guides the transcription with vocabulary or the text before the clip. Providers without prompt support ignore it.
- **Speech format:** the endpoint returns `pcm` by default, which is headerless 16-bit audio and not a WAV file. Set `mp3`, or `wav` on Gemini TTS, for a playable file.
- **Transcription size:** the audio is sent inline as base64, up to 25 MiB. `spring.ai.openrouter.audio.transcription.max-inline-audio-size` raises the limit.
- **No streaming transcription:** OpenRouter has none, so `TranscriptionModel.stream(...)` fails with `UnsupportedOperationException`.
