# Changelog

Notable changes in each release. The full notes for each release are on the [Releases page](https://github.com/Subhransu-De/openrouter-spring-ai/releases).

## Unreleased

### Upgrade notes

- A streamed chunk's message metadata, and the refusal in its generation metadata, now hold only that chunk's logprobs, refusal, annotations, extensions and deprecated reasoning keys, not everything received so far. The chunk that finishes a choice holds them all, so the aggregated message is unchanged. A choice that never gets a finish reason aggregates only its last chunk's values.
- `extraBody` no longer checks `transforms`, which is gone from OpenRouter's API. Turn context compression off with the `context-compression` plugin instead. See [Extra request fields](docs/chat.md#extra-request-fields).
- Decisions requests go to `/decisions` under the base URL, `https://openrouter.ai/api/v1/decisions` by default, instead of `/api/alpha/decisions`. A gateway or an allowlist that names the alpha path needs the new one. Errors report `/decisions` as the endpoint.
- The `OpenRouterReasoningOptions` constructor has three more parameters. Use `OpenRouterReasoningOptions.builder()`, which stays the same when OpenRouter adds a field.
- The starter now pins Spring Boot 4.2.1 and Spring AI 2.1.1.

### Added

- `extraBody` accepts any request field without a typed option, such as `plugins`, `cache_control` or `stop_server_tools_when`, in both request modes, and `providerExtraBody` any provider field, such as `tee` or `options`. A field that the library or a typed option writes is still rejected. See [Extra request fields](docs/chat.md#extra-request-fields).
- `serverTools` on `OpenRouterChatOptions` and `spring.ai.openrouter.chat.server-tools` for the tools that OpenRouter runs itself, such as `openrouter:web_search` and `openrouter:web_fetch`, in both request modes. See [Server tools](docs/chat.md#server-tools).
- `summary`, `mode` and `context` on `OpenRouterReasoningOptions`, the `FAST`, `SCALE` and `ULTRAFAST` service tiers, and the `grammar` and `python` response formats of Chat Completions.
- `stopSequences` in Responses mode, which rejected them before. OpenRouter now takes `stop` there.
- Image options `responseFormat("url")`, `user`, `markup`, `imageEditDetails`, `frameCount` and `frameDurationMs`, all but the edit details also as properties. `OpenRouterImageGenerationMetadata.imageEditDetails()` returns the state to continue an edit with. See [Images](docs/images.md#image-url).
- Speech and transcription requests take the provider preferences `order`, `ignore` and `allowFallbacks`, which were rejected before, and `providerExtraBody` for `only`, `zdr` and `options`.
- `inputReferences` on `OpenRouterAudioSpeechOptions` for voice cloning, and `prompt` on `OpenRouterAudioTranscriptionOptions`.
- `SpeechRequest.builder()`, with `OpenRouterApi.speechResponse(...)` for speech with timings, a download URL or separated tracks, and `speechEvents(...)` for speech as events. See [Timings, download links and tracks](docs/audio.md#timings-download-links-and-tracks).
- `assets` and `reference_date` on the low-level `DecisionsRequest`, and every answer field of the question types that Spring AI does not have. See [Other question types](docs/decisions.md#other-question-types).
- `OpenRouterApi` methods for rerank, the model catalogue, `/generation`, `/credits`, `/key`, videos, asynchronous image and speech jobs, and batches. See [Other endpoints](docs/endpoints.md).
- Independent Responses streaming limits under `spring.ai.openrouter.chat.responses-stream.{max-size,max-chunks,max-duration}` (and matching `OpenRouterChatModel.Builder.responsesStreamMax*` methods), inheriting from `tool-call-aggregation.*` when unset.
- `OpenRouterProviderPreferences.mutate()` so per-request provider overrides can change individual preferences without discarding default restrictions.
- Each published module includes a CycloneDX bill of materials, `-cyclonedx.json` and `-cyclonedx.xml`, beside its jar.

### Fixed

- The `provider` properties of speech and transcription, such as `spring.ai.openrouter.audio.speech.provider.data-collection`, are in the configuration metadata, so IDEs complete them, and they bind in a native image.
- Streams with logprobs, reasoning, reasoning details, refusals or annotations no longer cost more for each chunk received. A 4,000-token logprobs stream took 4.7 s and allocated 10 GiB in the mapper; it now takes 35 ms.
- Completed SSE streams now allow a short bounded EOF drain after protocol termination so HTTP/1.1 keep-alive connections return to the pool instead of opening a fresh TCP/TLS connection per stream, while still cancelling promptly on held-open bodies or early subscriber cancellation.
- Auto-configuration no longer marks the default `JsonMapper` fallback as a custom mapper when no unique `JsonMapper` bean is present, keeping the streaming blocking decoder and direct SSE event reader active.

## [0.4.0](https://github.com/Subhransu-De/openrouter-spring-ai/releases/tag/v0.4.0) - 2026-11-29

Adds an experimental `DecisionModel` on OpenRouter's Decisions API, maps chat replies to Spring AI 2.1 message parts, and adds per-call chat headers and `OpenRouterConnectionDetails`.

### Upgrade notes

- Chat replies are Spring AI 2.1 message parts. Read reasoning with `AssistantMessage.getReasoning()`: the `openrouter.reasoning`, `openrouter.reasoning_details`, `openrouter.responses.output_items` and `openrouter.responses.reasoning_items` keys and `OpenRouterMetadata.reasoning(...)` are deprecated, still written in 0.4.0 and removed in 0.5.0. Messages stored by 0.3.0 still replay from those keys.
- Streamed Chat Completions tool calls now send partial `ToolCallPart` chunks with the arguments before the complete call. `getToolCalls()` and `ToolCallingAdvisor` ignore them; code that counts raw chunks sees more of them.
- A tool-call-only reply no longer has an empty `TextPart`; `getText()` is still `""`.
- A refusal now reports the finish reason category `FILTERED` instead of `COMPLETED`.
- In Responses mode, an assistant message whose text or tool calls you edit now replays its items with the edited values; 0.3.0 rejected it as a stale output snapshot. Parts replay in part order.
- In Responses mode, a generated image in an assistant message is skipped on replay, as in Spring AI; 0.3.0 rejected the message.
- A Responses stream whose first event is not `response.created` is grouped under a generated id, so its aggregated message has that id instead of the response id, even if `response.created` arrives later.
- A Responses `response.output_item.done` event without `output_index` no longer emits its text, image or refusal; the terminal output places the item. OpenRouter always sends the index.

### Added

- Ordered message parts in both request modes, for `call` and `stream`: reasoning, text, tool calls and generated media, with the provider's `reasoning_details` or Responses reasoning item as the reasoning part's payload, and Responses server-side items as `UnknownPart`. The request mappers replay reasoning from the parts and skip reasoning that another provider signed. See [Reasoning](docs/chat.md#reasoning).
- Streamed chunks carry the response id and indexed partial parts, so Spring AI's `MessageAggregator` rebuilds the message that `call` returns. Chat Completions media stays on its chunk and is not aggregated, as in Spring AI's OpenAI model, so an aggregated message replays without it while the `call` message replays it.
- `UserMessage` text and media are sent in their part order.
- `customHeaders` on `OpenRouterChatOptions` and `spring.ai.openrouter.chat.custom-headers` for HTTP headers on chat requests, in both request modes, in calls and streams. Request headers merge into the defaults by name. Headers the client sets itself, such as `Authorization`, and malformed names or values are rejected. HTTP error details redact header values of eight or more characters. `OpenRouterApi` has matching overloads that take headers. See [Custom headers](docs/chat.md#custom-headers).
- `verbosity` in Responses mode, sent as `text.verbosity`. 0.3.0 rejected it there.
- The `wav` speech format, which OpenRouter supports for Gemini TTS.
- Transcription token counts are also the standard `Usage` of the response, so Spring AI's model usage metrics count them.
- `OpenRouterConnectionDetails`, a Spring Boot `ConnectionDetails` bean that supplies the base URL and API key of the auto-configured `OpenRouterApi`. The default bean reads `spring.ai.openrouter.base-url` and `spring.ai.openrouter.api-key`; an application bean replaces it. See [Connection details](docs/production.md#connection-details).
- `OpenRouterDecisionModel`, an experimental Spring AI `DecisionModel` on OpenRouter's alpha Decisions API, with yes or no, choice and score questions, text, field, conversation and media inputs (images, audio, video and PDFs), refusals, usage with cost and decision observations. It is opt-in with `spring.ai.model.decision=openrouter` and configured under `spring.ai.openrouter.decision.*`. See [Decisions](docs/decisions.md).

## [0.3.0](https://github.com/Subhransu-De/openrouter-spring-ai/releases/tag/v0.3.0) - 2026-11-25

Moves to Spring Boot 4.2.0 and Spring AI 2.1.0, and adds an input type for embedding models that distinguish queries from documents.

### Upgrade notes

- Raises the baseline to Spring Boot 4.2.0 and Spring AI 2.1.0, including Spring AI 2.1's `ToolCallDecisions` confirmation forwarding in `OpenRouterToolCallingManagers.withFailurePolicy(...)`. Update any `spring-ai-bom` import to 2.1.x: a 2.0.x import overrides the Spring AI version the starter brings in, and 0.3.0 does not support it. Applications on Boot 4.1 or Spring AI 2.0 stay on 0.2.0.
- Do not move a 0.2.0 application to Spring AI 2.1 without moving to 0.3.0. In 0.2.0, the manager from `OpenRouterToolCallingManagers.withFailurePolicy(...)` does not forward Spring AI 2.1's tool-call confirmation, so a resumed confirmation fails with `UnsupportedOperationException`.

### Added

- `inputType` on `OpenRouterEmbeddingOptions`, `spring.ai.openrouter.embedding.input-type`, and `input_type` on `EmbeddingsRequest` (keeping previous constructors) for embedding models that distinguish or require an input role such as `query` or `document`.

## [0.2.0](https://github.com/Subhransu-De/openrouter-spring-ai/releases/tag/v0.2.0) - 2026-11-18

Adds speech, transcription and document embedding models, so every Spring AI model interface that OpenRouter can serve is implemented. Adds typed chat options and session and trace fields, and renames several public names.

### Upgrade notes

- Public names now follow OpenRouter's terms and the library's own patterns. Where an item does not say that the old name still works, code that uses the old name no longer compiles, and a Boot key or value with the old name no longer binds:
  - `OpenRouterRequestMode.OPENAI_CHAT_COMPLETIONS` and `OPENAI_RESPONSES` are `CHAT_COMPLETIONS` and `RESPONSES`, because the requests go to OpenRouter. Set `spring.ai.openrouter.chat.request-mode` to `chat-completions` or `responses`. Validation messages name the modes `CHAT_COMPLETIONS` and `RESPONSES`, so tests or alerts that match the old message text need updating. The old `request-mode` values fail at startup with a binding error that names the key.
  - The sealed interface `OpenRouterHttpException` is `OpenRouterHttpFailure`, as with `OpenRouterFailure`, because `catch` cannot name an interface. The record that was `OpenRouterHttpFailure` is `OpenRouterHttpFailureDetails`, and `getFailure()` is `getFailureDetails()`.
  - `OpenRouterImageOptions.Builder.providerOptions(...)` and `getProviderOptions()` are `providerExtraBody(...)` and `getProviderExtraBody()`, and `spring.ai.openrouter.image.provider-options.*` is `spring.ai.openrouter.image.provider-extra-body.*`. As with `providerExtraBody` on chat options, it holds raw fields of the wire `provider` object, with wire field names; settings for one upstream provider go under `options.<provider-slug>`. Unlike chat, a per-request map replaces the default map instead of merging with it by key, and any key is accepted without validation, where chat accepts only its listed keys. The name `provider` stays free for typed image routing. Boot binds a list into this map as a map keyed by index, and properties files and environment variables give booleans and numbers as strings, so set such values with `OpenRouterImageOptions.builder().providerExtraBody(Map)`. The old names keep working until 1.0.0 and are deprecated. The old key logs a warning when it is set alone, and fails startup when `spring.ai.openrouter.image.provider-extra-body` is set too.
  - `OpenRouterApi.Builder.applicationTitle(...)` and `applicationCategories(...)` are `appTitle(...)` and `appCategories(...)`, as in `spring.ai.openrouter.app.*`. The old methods keep working until 1.0.0 and are deprecated.
  - The image response metadata keys `openrouter.usage` and `openrouter.event_type` are `openrouter.image.usage` and `openrouter.image.event_type`. Read them with `OpenRouterUsage.from(imageResponse)` or the `OpenRouterMetadata.IMAGE_USAGE` and `IMAGE_EVENT_TYPE` constants. Code that reads the old string keys still compiles and gets `null`.
  - In `api.dto`, `StreamError` is `ResponseError`, because non-stream responses use it too, `Function` is `FunctionDefinition`, so it no longer clashes with `java.util.function.Function`, and `ImagesStreamEvent.ERROR_EVENT` is `ERROR`, like `PARTIAL_IMAGE` and `COMPLETED`.
  - `OpenRouterToolExecutionExceptionProcessor.DEFAULT_FAILURE_PAYLOAD` is `DEFAULT_FAILURE_RESULT`. Its value is unchanged.
  - `api.errors.OpenRouterApiException` is `OpenRouterInBandErrorException`, because it is not the parent of `OpenRouterTransientApiException` and `OpenRouterNonTransientApiException` and catches neither. It is still the error inside an HTTP 200 Chat Completions or image body or stream, and its behavior is unchanged.
  - `OpenRouterChatModel`, `OpenRouterEmbeddingModel` and `OpenRouterImageModel` builders take `options(...)`, as Spring AI's own model builders do. `defaultOptions(...)` keeps working until 1.0.0 and is deprecated.

- Boot auto-configuration now looks up a `JsonMapper` bean, not any `ObjectMapper`. With Boot's Jackson auto-configuration, its `@Primary` `JsonMapper` was already the one used, so nothing changes. An application that defines its own `JsonMapper` and also has an `XmlMapper` or `CBORMapper` no longer fails at startup. A plain `ObjectMapper` bean is no longer picked up; declare it as a `JsonMapper`. See [HTTP customization](docs/production.md#http-customization).
- When `spring.http.clients.connect-timeout` is set and `spring.ai.openrouter.connection.timeout` is not, OpenRouter blocking calls now connect with Boot's value, as streams already did, instead of the 2m default. An explicit `connection.timeout` still bounds blocking connects. The new `spring.ai.openrouter.connection.connect-timeout` overrides both. `connection.timeout` stays the blocking read timeout and the stream idle guard. `OpenRouterConnectionProperties.getTimeout()` never returns `null`: `setTimeout(null)` now restores the 2m default instead of turning the stream guard off. Use `OpenRouterApi.Builder.timeout(null)` for that. See [Timeouts](docs/production.md#timeouts).
- `OpenRouterChatOptions.setOutputSchema`, `setToolCallbacks` and `setToolContext`, the five `OpenRouterEmbeddingOptions` setters, and `copy()` on the chat, embedding and image options are removed, as in Spring AI 2.0, whose options are immutable. RC code that calls them no longer compiles. Replace `options.setModel(m)` with `options = options.mutate().model(m).build()`, and `options.copy()` with `options.mutate().build()`. See [Option snapshots](docs/chat.md#per-request-options).
- With two or more `RetryTemplate`, `ObservationRegistry` or `JsonMapper` beans and no `@Primary`, the auto-configuration now falls back to Spring AI's default retry policy, a no-op registry or a default `JsonMapper`, as the official Spring AI providers do, instead of failing at startup. When it skips an application `JsonMapper` or plain `ObjectMapper` this way, it logs a warning.
- An embedding call or `dimensions()` probe with no model now fails with `IllegalArgumentException` before any request, as image calls already did. OpenRouter requires a model for embeddings, so these requests could not succeed. Set `spring.ai.openrouter.embedding.model`, pass a model in the request options, or set `spring.ai.model.embedding=none`.
- A tool failure whose cause is not a `RuntimeException`, such as an `IOException` or an `Error`, now propagates from `OpenRouterToolExecutionExceptionProcessor` instead of becoming the fixed failure result, and so does Spring Security's `ClientAuthorizationException` when it is on the classpath, as with Spring AI's default processor. Applications that relied on that result for checked exceptions should catch them in the tool. See [Tool failure policy](docs/chat.md#good-to-know).
- The auto-configuration classes are `final`. They were never supported API.
- When `outputSchema` and `responseFormat` are both set, the output schema is now sent and a warning names both options. Before, `responseFormat` won without a word, so a default `spring.ai.openrouter.chat.response-format` silently discarded the schema that `ChatClient.entity(...)` supplies. A request that sets either option now replaces both defaults, as in Spring AI's OpenAI options, where both write one field. Configurations that set both in the same place and relied on `responseFormat` should drop `output-schema`. See [Structured output](docs/chat.md#structured-output).
- `toolChoice` `required` or a named function now fails before the request when the request has no tools, and a named function must name one of the request's tools. `auto` and `none` are left out of a request without tools instead of being sent. A Boot default `tool-choice=required` therefore fails each request that has no tools. See [Tool choice](docs/chat.md#good-to-know).
- Some invalid options now fail when the options are built, so a Boot default fails at startup instead of at the first request: a blank `response-format.schema`, a `tool-choice` string other than `auto`, `none` or `required`, and a null element in `models`, `stopSequences`, `modalities`, provider `order`, `ignore` or `quantizations`, or image `inputReferences`.
- `modalities` are lower-cased when the options are built, so `Image` is sent as `image` and the audio-output checks recognize `Audio`.
- Option error messages now name the option, echo the value and list what is allowed. Tests that match the old texts, such as `Unsupported or reserved extraBody key`, `Unsupported verbosity value` or `Unsupported input media MIME type`, need updating. A non-numeric `top_logprobs`, `preferred_min_throughput`, `preferred_max_latency` or `max_price` entry is now an `IllegalArgumentException` that names the key, not a bare `NumberFormatException`.
- The new enum overloads, such as `effort(OpenRouterReasoningEffort)` and `modalities(OpenRouterModality...)`, make a literal `null` argument ambiguous: `builder.effort(null)` or `modalities(null)` no longer compiles. Cast it, as in `effort((String) null)`, or leave the call out.
- Timeouts, connection failures and connections that close mid-response now raise `OpenRouterTransportException` (kind `TIMEOUT`, `CONNECT` or `IO`) instead of `ResourceAccessException` for blocking calls, and instead of Reactor's `TimeoutException`, `WebClientRequestException` or a `WebClientResponseException` wrapping an I/O error for streams. The original exception is the cause, so code that walks the cause chain still finds it, but a `catch (ResourceAccessException ex)` or a Reactor `onErrorResume(TimeoutException.class, ...)` no longer matches. Retries do not change: the model's retry policy still decides on the original exception, so Spring AI's default policy retries a blocking transport failure as before, a policy without `ResourceAccessException` still does not, and streams still do not retry these failures. A `RetryListener` now receives the `OpenRouterTransportException`. See [Errors and retries](docs/production.md#retries-and-billing).
- An SSE event or streamed image JSON body over `max-response-body-size` now raises `OpenRouterLimitExceededException` with the new `STREAMING_EVENT_BYTES` limit instead of `DataBufferLimitException` (or a `WebClientResponseException` wrapping it). The chat audio limits now raise `OpenRouterLimitExceededException` with the new `CHAT_AUDIO_BYTES` and `CHAT_AUDIO_CHOICES` limits instead of a plain `NonTransientAiException`. Both are still non-transient and not retried. An exhaustive `switch` over `OpenRouterLimitExceededException.Limit` without a `default` no longer compiles, and `Limit.getProperty()` is now nullable: it returns `null` for the fixed audio limits.
- Exception messages now include the category, and in-band and choice failures also the endpoint, the derived status and the choice index, for example `OpenRouter /chat/completions request failed with status 503 SERVICE_UNAVAILABLE, category PROVIDER_UNAVAILABLE`. Code or log alerts that match the full message text need updating. Provider text is still kept out of messages.
- `getErrorDetails()` on `OpenRouterHttpFailure`, `OpenRouterInBandErrorException`, `OpenRouterChoiceFailure` and the choice exceptions, and `OpenRouterErrorDetails.metadata()`, never return `null`. Passing `null` details to a constructor stores empty details with the `UNKNOWN` category, and absent metadata is a `MissingNode`, which Jackson still writes as `null`. Existing null checks become dead code. `OpenRouterChoiceFailure` is not sealed, so an implementation outside the library must not return `null` either.

### Added

- `OpenRouterAudioSpeechModel` implements Spring AI's `TextToSpeechModel` on `POST /audio/speech`. `call` returns the complete audio, and `stream` emits the bytes as they arrive, without buffering the whole body. `OpenRouterAudioSpeechOptions` holds the portable model, voice, format and speed, plus `instructions`, the `dataCollection` provider preference, `user`, `sessionId` and `trace`. The format must be `mp3` or `pcm`. OpenRouter does not apply `order`, `only` or `ignore` to speech, so a provider preference other than `dataCollection` is rejected before the request. Boot properties are under `spring.ai.openrouter.audio.speech.*`. The bean is opt-in: set `spring.ai.model.audio.speech=openrouter`. See [Text-to-speech](docs/audio.md#text-to-speech).
- `OpenRouterAudioTranscriptionModel` implements Spring AI's `TranscriptionModel` on `POST /audio/transcriptions`. The audio resource is sent inline as base64, up to a 25 MiB limit that `spring.ai.openrouter.audio.transcription.max-inline-audio-size` raises to at most 1 GiB, or as a URL that the provider downloads when `sendAudioUrl` is set. `OpenRouterAudioTranscriptionOptions` holds the language, temperature, `json` or `verbose_json` response format, timestamp granularities, diarization, key terms, audio format and `dataCollection` preference. `OpenRouterTranscriptionMetadata.from(transcription)` reads usage, segments, words and entities. Boot properties are under `spring.ai.openrouter.audio.transcription.*`. The bean is opt-in: set `spring.ai.model.audio.transcription=openrouter`. See [Transcription](docs/audio.md#transcription).
- `OpenRouterDocumentEmbeddingModel` implements Spring AI's `DocumentEmbeddingModel`, so text and image `Document`s embed into one vector space on models that accept images. Each document is one input entry with a `text` or `image_url` part; image URLs, bytes and data URLs map as in chat. Results follow the input order and carry the document id and modality. Non-image media fails before the request. The bean is opt-in: set `spring.ai.model.embedding.multimodal=openrouter`. It shares `spring.ai.openrouter.embedding.*` with `OpenRouterEmbeddingModel`, so text queries and image documents use the same model. `api.dto.EmbeddingInput` is the wire entry. See [Text and image documents](docs/embeddings.md#text-and-image-documents).
- The audio models are opt-in, unlike chat, embedding and image models, because Spring AI's other audio providers also create their models when the selector is unset. An application that already uses one keeps a single `TextToSpeechModel` and `TranscriptionModel` after upgrading.
- Typed `logprobs`, `topLogprobs`, `logitBias`, `verbosity`, `promptCacheKey`, `promptCacheOptions` and `prediction` chat options, named as in Spring AI's `OpenAiChatOptions` where it has the same option, and Boot properties for all but `prediction`. `OpenRouterPromptCacheOptions` sends `prompt_cache_options`, whose explicit mode caches only the blocks marked with an `OpenRouterCacheBreakpoint`; the mode is required, because it turns off automatic caching. `topLogprobs`, `promptCacheKey` and `promptCacheOptions` work in both request modes; Responses rejects the others before the request. A typed option and the same `extraBody` key are rejected together, when the options are built or when defaults and request options merge, as the provider `sort` extension already was; the `extraBody` keys keep working. `OpenRouterLogprobs.from(message)` reads the log probabilities of calls and streams as typed tokens, next to the existing `openrouter.choice.extensions` metadata. `ChatCompletionRequest` and `ResponsesRequest` gain matching components and builder setters, and `api.dto` gains `Prediction` and `PromptCacheOptions`. See [Log probabilities, logit bias, verbosity and predicted output](docs/chat.md#log-probabilities) and [Request-level cache controls](docs/chat.md#prompt-cache-options).
- `sessionId` and `trace` options on chat, embedding and image options, and `session-id` and `trace.*` Boot properties, send OpenRouter's `session_id` and `trace` fields. A session keeps the chat requests of one conversation on the same upstream provider, which helps prompt-cache hits, and groups requests in OpenRouter's observability output. `trace` takes the five named fields of `OpenRouterTrace` plus custom metadata keys. Both work in Chat Completions and Responses mode, in calls and streams. A `sessionId` over 256 characters is rejected when the options are built. The `api.dto` requests gain `sessionId` and `trace` components. The chat request builders gain matching setters, and `EmbeddingsRequest` and `ImagesRequest` keep their previous constructors. See [Sessions and traces](docs/chat.md#sessions-and-traces).
- `OpenRouterFailure`, implemented by every library failure (HTTP, in-band, choice, transport, protocol, truncated and limit exceptions), exposes `getCategory()` and `isTransient()`, so one `catch (RuntimeException ex)` and one `instanceof` handle them all. `isTransient()` reports whether the failure is temporary, also for an `OpenRouterInBandErrorException` raised inside a stream, which is never a `TransientAiException`. See [Errors and retries](docs/production.md#retries-and-billing).
- `OpenRouterHttpFailure.getRetryDelay()` returns the `Retry-After` delay without the two-step null check.
- `OpenRouterLimitExceededException.isStreamStateLimit()` tells a limit on stream state the library assembles from a limit on an HTTP body or SSE event, instead of testing `getStatusCode() == null`.
- `OpenRouterProtocolException.getKind()` (`EMPTY_BODY`, `DECODE`, `MISSING_FIELD` or `CONTRACT`) and `getEndpoint()` tell an empty body from a broken contract without matching message text. The existing constructors report `CONTRACT` with no endpoint. See [Protocol errors](docs/production.md#retries-and-billing).
- `OpenRouterErrorDetails.empty()` and `OpenRouterChoiceErrorDetails.empty()` return details that carry nothing.
- [Errors and retries](docs/production.md#retries-and-billing) documents errors inside an accepted stream, transport failures, and that an unlisted 5xx status, such as 501 or 520 to 523, has the `UNKNOWN` category and is not retried. That policy is unchanged.
- `OpenRouterReasoningOptions.builder()` and `OpenRouterProviderPreferences.builder()` set only the fields you name, instead of a positional constructor with `null` for the rest. The constructors stay. See [Routing](docs/chat.md#routing).
- `OpenRouterReasoningEffort`, `OpenRouterProviderSort`, `OpenRouterDataCollection`, `OpenRouterQuantization` and `OpenRouterModality` hold the values OpenRouter documents, with builder overloads that take them. The String setters stay for values OpenRouter adds later. An undocumented value is still sent, and each distinct value is logged once as a warning. IDE hints list the values for the matching `spring.ai.openrouter.*` keys. See [Routing](docs/chat.md#routing).
- `OpenRouterUsage.getCostDetails()` returns OpenRouter's cost breakdown (upstream total, prompt cost, completion cost and server-tool cost) for chat, embeddings and images in both request modes, and `getByok()` reports whether the request used your own provider key. See [Observability](docs/production.md#cost-and-monitoring).
- Typed readers replace `instanceof` checks, casts and string keys when reading responses. Apart from the two image keys renamed in the upgrade notes, every metadata key keeps its name and value shape.
  - `OpenRouterUsage.from(...)` reads the usage of a `ChatResponse`, `EmbeddingResponse` or `ImageResponse` and never returns `null`. Without provider usage, token counts are `0` and other values `null`. See [Observability](docs/production.md#cost-and-monitoring).
  - `OpenRouterMetadata` makes every metadata key public (including `IMAGE_USAGE` for `openrouter.image.usage`) and reads reasoning, refusals, the native finish reason, the Responses status and the streamed choice index (`openrouter.choice_index`, `0` when absent) without casts. See [Request modes](docs/chat.md#usage-and-cost).
  - `OpenRouterFinishReason.from(generation)` reads the upper-case mapped and lower-case provider spellings of a finish reason; `getFinishReason()` is unchanged.
  - `OpenRouterAudioOutput.from(message)` reads the output audio transcript, format, id and expiry as a record. See [Chat audio output](docs/chat.md#audio-output).
  - `OpenRouterImageGenerationMetadata.from(generation)` reads image metadata without a cast and `isPartial()` tells a streamed preview from a completed image. `OpenRouterMedia.bytes(media)` returns the bytes of generated images (base64 data URLs) and output audio (raw bytes).
- `OpenRouterRestClientCustomizer` and `OpenRouterWebClientCustomizer` beans customize only the OpenRouter clients, after Boot's global customizers and before OpenRouter's credentials and base URL. See [HTTP customization](docs/production.md#http-customization).
- `spring.ai.openrouter.connection.connect-timeout` sets an OpenRouter-only connect timeout for blocking calls.
- Startup warns when OpenRouter's tool failure policy also handles another provider's chat model, which happens next to another provider starter with `spring.ai.model.chat` unset.
- The core module registers its wire-type runtime hints in `META-INF/spring/aot.factories`, so native images get them without the auto-configuration.
- `OpenRouterChatModel.getOptions()` now declares `OpenRouterChatOptions`, so OpenRouter-only defaults need no cast, and `OpenRouterEmbeddingModel` and `OpenRouterImageModel` gain a typed `getOptions()`.
- Every `spring.ai.openrouter.*` key, nested provider, reasoning, audio and response-format keys included, has an IDE description, and the jar ships `META-INF/spring-autoconfigure-metadata.properties` so Boot can skip the auto-configurations by class condition without loading them.
- Startup reports `spring.ai.retry.on-http-codes`, `exclude-on-http-codes` or `on-client-errors` when set, because OpenRouter models do not use them. It is an INFO message when a Spring AI provider that reads those keys, such as Mistral or Ollama, is active, and a warning otherwise. See [Retries](docs/production.md#retries-and-billing).
- [Getting started](docs/getting-started.md#install) explains what happens next to another provider starter: with a `spring.ai.model.*` selector unset, both providers create a model of that type, and consumers that take a single `ChatModel` or `EmbeddingModel` fail.

### Changed

- The POMs on Maven Central for `openrouter-spring-ai`, `openrouter-spring-ai-autoconfigure` and `openrouter-spring-ai-starter` now list only what a consumer resolves: compile dependencies with their versions, and no test dependencies, build configuration or parent link. The dependencies and their versions are unchanged. The parent POM `openrouter-spring-ai-parent` is no longer published, because no published module refers to it. The artifact names and descriptions on Maven Central are rewritten for users of the library.
- In Responses mode, setting both `maxTokens` and `maxCompletionTokens` to different values logs a warning. `maxCompletionTokens` is still sent as `max_output_tokens`; it is not rejected, because options merge field by field and a default of one with a request value of the other is a valid combination.
- The `imageConfig` property description now matches its behavior: `image_config` is sent whenever it is set, not only with the image modality.
- Embedding dimension discovery no longer holds a monitor during its HTTP call, so a virtual thread that runs it no longer pins its carrier thread on JDK 21 to 23.
- The starter no longer re-registers Spring AI's `SpringAiRetryAutoConfiguration` in its own imports file; Spring AI's retry module registers it.

### Fixed

- Retained error bodies, diagnostics and metadata redact the configured API key and its percent-encoded and JSON `\u`-escaped forms. This now includes errors inside a successful response, a stream event or a choice, which before relied on generic credential patterns only and missed encoded forms and keys without an `sk-` prefix.

## [0.1.0](https://github.com/Subhransu-De/openrouter-spring-ai/releases/tag/v0.1.0) - 2026-11-04

The first stable release. Moves the baseline to Spring Boot 4.1.2 and Spring AI 2.0.2, retries transient errors inside successful responses, reports every wire-contract violation as `OpenRouterProtocolException`, and allocates less on streaming and request paths.

### Upgrade notes

- A transient error inside an HTTP 200 response from Chat Completions, embeddings or images now raises `OpenRouterTransientApiException` instead of `OpenRouterApiException`, and the blocking retry policy retries it. Each retry sends the request again. To limit retries, set `spring.ai.retry.max-attempts` or supply a `RetryTemplate` bean. See [Errors and retries](docs/production.md#retries-and-billing).
- A child context now checks `ToolCallingManager` beans it inherits from a parent context without validation of its own. Startup fails if such a parent declares a manager without an OpenRouter failure policy, or a custom manager that is not a singleton. The parent and sibling contexts are not changed. See [Parent contexts](docs/chat.md#good-to-know).
- The `ObjectMapper` passed to `OpenRouterApi.Builder.objectMapper(...)` now serializes every request body, bypassing JSON converters and codecs registered on the `RestClient.Builder` and `WebClient.Builder`. Boot auto-configuration always passes one (the application's `ObjectMapper`, or a default mapper), so this applies to every Boot application. See [HTTP customization](docs/production.md#http-customization).
- Chat `stream()` with invalid options returns a `Flux` that fails on subscription instead of throwing when called.

### Changed

- The default `spring.ai.openrouter.chat.tool-call-aggregation.max-chunks` is 8192 instead of 1024, for Chat Completions and Responses. The 1 MB byte limit is unchanged. See [Tool-call assembly limits](docs/production.md#stream-limits).
- Streaming and request paths allocate less memory, most for long tool-call streams.
- A response that breaks the wire contract now raises `OpenRouterProtocolException` in every request mode, for calls and streams. This covers undecodable JSON, blank or conflicting tool names, embedding count, index or dimension mismatches, and invalid audio fragments. RC3 raised `IllegalStateException` or `IllegalArgumentException` for some of these. Catch `OpenRouterProtocolException` instead. [#211](https://github.com/Subhransu-De/openrouter-spring-ai/pull/211)
- `extraBody` accepts `transforms`. Send an empty list to turn off OpenRouter's middle-out transform. [#211](https://github.com/Subhransu-De/openrouter-spring-ai/pull/211)
- The library is built and tested with the Jackson version that Spring Boot manages, instead of forcing Jackson 3.2.3. [#210](https://github.com/Subhransu-De/openrouter-spring-ai/pull/210)
- The baseline is Spring Boot 4.1.2 and Spring AI 2.0.2. [#228](https://github.com/Subhransu-De/openrouter-spring-ai/pull/228), [#229](https://github.com/Subhransu-De/openrouter-spring-ai/pull/229)

### Fixed

- Embedding error envelopes take precedence over vectors, and fractional embedding indexes fail.
- A Responses event without a `type`, or an output item that is not a JSON object, fails as a protocol error.
- `cache_write_tokens` maps to `Usage.getCacheWriteInputTokens()` in both request modes.
- A buffered tool call no longer replaces newer usage, and stream observations keep each choice and its metadata.
- Nested provider and reasoning properties bind in native images and appear in IDE metadata.
- A blank structured-output schema fails before the request is sent, and a named `tool_choice` serializes with `type` first.
- Encoded echoes of the API key are redacted from retained error bodies.

### Documentation

- The README is now a short landing page. Usage guides are in [`docs/`](docs/README.md), build and quality-check guidance is in `CONTRIBUTING.md`, and release history is in this file.
- Diagrams replace long explanations of the architecture, model selection, option composition, request modes, tool calling, reasoning replay, cache breakpoints, stream retries, limits, chat audio output and the Garage demo.

## [0.1.0-RC3](https://github.com/Subhransu-De/openrouter-spring-ai/releases/tag/v0.1.0-RC3) - 2026-10-02

Adds strict function tools, explicit cache breakpoints, optional request and response extensions, embedding metadata and dimension discovery, cumulative Responses state limits, PDF, audio and video inputs, and streaming chat audio output.

### Upgrade notes

- RC2 code that calls a `ChatCompletionRequest` or `ResponsesRequest` constructor no longer compiles. Build the requests with `builder()` instead. See [Supported API and nullability](docs/api.md#compatibility-of-low-level-requests).
- The [RC2 README](https://github.com/Subhransu-De/openrouter-spring-ai/blob/v0.1.0-RC2/README.md) describes the RC2 API.

## [0.1.0-RC2](https://github.com/Subhransu-De/openrouter-spring-ai/releases/tag/v0.1.0-RC2) - 2026-09-19

Focuses on response correctness, streaming reliability, and clearer integration contracts, and adds structured-output properties and explicit tool-failure policies.

- The repository is now `Subhransu-De/openrouter-spring-ai`. Maven coordinates and Java packages are unchanged. RC2 corrects the module backlinks in the published metadata.

## [0.1.0-RC1](https://github.com/Subhransu-De/openrouter-spring-ai/releases/tag/v0.1.0-RC1) - 2026-09-12

The first release candidate: native OpenRouter chat, embedding, and image support for Spring AI, with Chat Completions as the default and Responses as an experimental opt-in.

- The published RC1 metadata keeps broken module backlinks from before the repository rename. Published metadata cannot be changed in place.
