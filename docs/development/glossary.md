# Glossary

The words the developer and the agents use for this project, in code, docs and conversation. Each term has one meaning. The words under _Avoid_ are the ones that have been used for it, or confused with it. A new word goes in when the developer agrees on it.

Words for tests are in [testing.md](testing.md).

## Providers

- **Inference provider**: OpenRouter, the service this library sends requests to. _In code_: `OpenRouterIdentifiers`. _Avoid_: gateway, aggregator, vendor.
- **Spring AI provider**: a library that implements Spring AI's model interfaces for one inference provider. This library is one. _Avoid_: integration, starter (the starter is one module of it).
- **Official Spring AI provider**: a Spring AI provider that the Spring AI project maintains, such as the ones for OpenAI, Anthropic and Ollama. _Avoid_: the other providers, native provider.
- **Upstream provider**: a company OpenRouter routes a request to, such as OpenAI, Anthropic or Together. _In code_: the wire field `provider`, which is a preferences object on a request and a name on a response. _Avoid_: vendor, host, backend.

_Avoid_ "provider" on its own. Say which of the four you mean.

## Models and routing

- **Spring AI model**: a class that implements one of Spring AI's model interfaces. _In code_: `OpenRouterChatModel`, `OpenRouterImageModel`, `OpenRouterEmbeddingModel`, `OpenRouterDecisionModel` and the audio models. _Avoid_: client, "model" on its own where it could mean a model id.
- **Model id**: OpenRouter's identifier for a language model, such as `openai/gpt-5.4-mini`. _Avoid_: model name, slug.
- **Fallback models**: the ordered list of model ids OpenRouter tries when the first one fails. _In code_: `OpenRouterChatOptions.models`. _Avoid_: model routing, "models" on its own.
- **Provider routing**: OpenRouter's choice of an upstream provider for one request. _Avoid_: "routing" for fallback models, and `route`, which is a separate raw wire field.
- **Provider preferences**: the request object that steers provider routing. _In code_: `OpenRouterProviderPreferences`. _Avoid_: provider options, routing options.

## Layers

- **Wire layer**: the HTTP client and the records that mirror OpenRouter's JSON, field for field. _In code_: the `api` package, with `OpenRouterApi`. _Avoid_: low-level layer, transport.
- **Wire type**: a record that mirrors one OpenRouter JSON shape. _In code_: the `api.dto` package. _Avoid_: DTO, payload, model.
- **Model layer**: the Spring AI models, their options, the response metadata and the exceptions. It speaks Spring AI. _In code_: the `chat`, `embedding`, `image`, `audio`, `decision` and `errors` packages.
- **Mapper**: a class that converts between wire types and Spring AI types. _In code_: the `mapper` packages. _Avoid_: converter, and "mapper" for Jackson's `JsonMapper`.
- **Supported API**: the types an application may depend on, listed in [api.md](../api.md). _Avoid_: public API, because Java visibility does not decide it.

## Requests

- **Chat Completions API**: OpenRouter's `/chat/completions` endpoint. _Avoid_: chat API, "chat" for the endpoint.
- **Responses API**: OpenRouter's `/responses` endpoint. Experimental in this library.
- **Request mode**: the setting that picks the Chat Completions API or the Responses API for a chat call. _In code_: `OpenRouterRequestMode`. _Avoid_: mode, endpoint, protocol.
- **Typed option**: a request field that has its own method on an options class. _Avoid_: native option, first-class option.
- **Extension field**: a JSON field the library has no typed member for. It goes out through `extraBody` and comes back in a wire type's `extensions` map. _In code_: `RequestExtensions`. _Avoid_: "extension" for a customizer bean or for a method beyond a Spring AI interface.
- **Option snapshot**: the copy an options object takes of the maps and lists it is given. _In code_: `OptionSnapshots`. _Avoid_: "snapshot" for recorded test data or golden files.

## Responses

- **Response metadata**: the keys this library sets on a Spring AI response, and their typed readers. _In code_: `OpenRouterMetadata`. _Avoid_: "metadata" for the request's `metadata` field or for an OpenRouter trace.
- **OpenRouter trace**: the `trace` and `session_id` request fields, which OpenRouter forwards to its broadcast destinations. _In code_: `OpenRouterTrace`. _Avoid_: "trace" or "tracing" for Micrometer.
- **Observation**: the Micrometer observation Spring AI records for a model call. _Avoid_: trace, telemetry.

## Failures

- **Failure**: any exception this library raises for an OpenRouter request. _In code_: `OpenRouterFailure`. _Avoid_: error, which is OpenRouter's word for what it sends.
- **HTTP failure**: OpenRouter answered with an error status. _In code_: `OpenRouterTransientApiException`, `OpenRouterNonTransientApiException`. _Avoid_: API error.
- **In-band error**: a top-level error inside a response that arrived with HTTP 200, in a body or in a stream. _In code_: `OpenRouterInBandErrorException`. _Avoid_: soft error, embedded error.
- **Choice error**: an error inside one entry of `choices`, while the response around it is valid. _In code_: `OpenRouterChoiceFailure`. _Avoid_: generation error.
- **Transport failure**: the request failed before a complete response arrived: a timeout, a refused connection or a broken connection. _In code_: `OpenRouterTransportException`. _Avoid_: network error, transient failure.
- **Protocol failure**: a response that does not have the minimum shape the library needs. _In code_: `OpenRouterProtocolException`. _Avoid_: parse error, malformed response.
- **Truncated response**: a response that ended before its protocol said it was complete. _In code_: `OpenRouterTruncatedResponseException`. _Avoid_: "truncated" for a reply that stopped at the token limit, which is the finish reason `LENGTH`.
- **Limit**: a cap this library puts on the size or duration of a response. _In code_: `OpenRouterLimitExceededException`. _Avoid_: "limit" for OpenRouter's rate limit, which is the error category `RATE_LIMIT`.
- **Transient**: a failure where the same request may succeed later. _In code_: `OpenRouterFailure.isTransient()`. It describes the failure; the retry policy decides whether the request is sent again. _Avoid_: retryable, and "transient" as another word for a transport failure.
- **Error category**: the group a failure falls in, which tells an application how to handle it. _In code_: `OpenRouterErrorCategory`. _Avoid_: error type, which is OpenRouter's more detailed `error_type`.
