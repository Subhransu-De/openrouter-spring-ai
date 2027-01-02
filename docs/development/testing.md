# Testing

The tests say how the library behaves. This page names the kinds of tests we have and how we decide to add, change or delete one.

## Kinds of tests

| Kind          | What it proves                                                                    | Where it lives                                                    |
| ------------- | --------------------------------------------------------------------------------- | ----------------------------------------------------------------- |
| WireMock test | The whole library behaves correctly against what OpenRouter really sends.         | `openrouter-spring-ai-starter`, in the `integration` test package |
| Unit test     | One behavior of one part, in isolation.                                           | `openrouter-spring-ai` and `openrouter-spring-ai-autoconfigure`   |
| Guard test    | The build keeps its structure: package rules, suppressions, native hints, wiring. | The `build-release` tags, and `config/gate-its`                   |

No test calls the real OpenRouter.

## WireMock tests

These are the most valuable tests we have. A WireMock test calls an auto-configured Spring AI model, and `OpenRouterMock` answers in place of OpenRouter. Everything between the two is real: the HTTP clients, SSE decoding, the mappers and the retries. It is the closest thing to a developer using the library.

Each WireMock test is one critical case. When you add or change an endpoint, read its page in the OpenRouter API reference and think through what can happen on the wire, however simple the endpoint looks. Streaming needs the most care, because that is where the cases are.

- **Success**, blocking and streamed.
- **Each event a stream can carry**: keep-alive comments, content deltas, tool-call fragments, the usage chunk, the end marker.
- **An error in the middle of a stream**, after content has arrived.
- **A stream that stops** before its end marker.
- **An in-band error** in a blocking response.
- **Each HTTP error status** OpenRouter documents for the endpoint, such as 400, 401, 429 and 503.
- **Retry**: what is sent again, and what is not.

A case is missing when the documentation describes it and no WireMock test covers it. A case is overlap when another WireMock test already covers it.

### Response bodies

The stubs are in `src/test/resources/openrouter-mock`: the request matchers under `mappings`, the response bodies under `__files`.

- A **recorded body** is a real OpenRouter response, changed only to remove ids and keys. Every success body is recorded.
- A **synthetic body** is written by hand from the shapes in the OpenRouter documentation, for a case that cannot be produced on demand, such as an error in the middle of a stream. Its file name starts with `synthetic-`.

The bodies that were here before this rule are not marked yet.

## Unit tests

A unit test is isolated: one behavior, one reason to fail, and a name that says what broke.

Each unit test carries two JUnit tags: its area, and one part of that area.

```java
@Tag("streaming")
@Tag("streaming.sse")
@Test
void keepsJacksonCauseForMalformedChunks() {
```

Two tags must not check the same thing. The tags are how we find overlap:

- **Before adding a test**, find its tag in the table and read the tests that carry it. If one already checks the behavior, there is nothing to add.
- **A test that fits two tags** checks two things. Split it.
- **A test that fits no tag** is a new part, or it is not a unit test.
- **Two tests under one tag that check the same behavior** are overlap. Delete one.

Delete a test also when the behavior it checks is gone.

### Tags

| Area            | Tag                              | Covers                                                                         |
| --------------- | -------------------------------- | ------------------------------------------------------------------------------ |
| `api`           | `api.request`                    | What the model layer puts in a request, in both request modes.                 |
|                 | `api.response`                   | What the model layer returns: content, finish reason, response metadata.       |
|                 | `api.options`                    | The options classes: builders, defaults, precedence, validation.               |
|                 | `api.extensions`                 | Extension fields: `extraBody`, reserved keys, unknown fields.                  |
|                 | `api.reasoning`                  | Reasoning options, reasoning in replies, and sending it back on the next turn. |
|                 | `api.wire`                       | Wire types and `OpenRouterApi`: field names, absent fields, unknown fields.    |
|                 | `api.contract`                   | The supported API as an application sees it, such as nullability.              |
| `http`          | `http.client`                    | How a request is sent: endpoint, headers, client customization.                |
|                 | `http.errors`                    | Failures: what is raised, with which details, and what is redacted.            |
|                 | `http.retry`                     | What is retried and what is not.                                               |
|                 | `http.limits`                    | Limits on blocking response bodies.                                            |
| `streaming`     | `streaming.sse`                  | Decoding server-sent events into chunks.                                       |
|                 | `streaming.lifecycle`            | How a stream ends: end marker, terminal events, truncation, cancellation.      |
|                 | `streaming.aggregation`          | Building one response from deltas: text, refusal, metadata.                    |
|                 | `streaming.limits`               | Limits on streams.                                                             |
| `tools`         | `tools.definition`               | The tool definitions and schemas sent to OpenRouter.                           |
|                 | `tools.calls`                    | Tool calls in a reply, and the round trip back to the model.                   |
|                 | `tools.execution`                | Running a tool: failures and the failure policy.                               |
|                 | `tools.stream-assembly`          | Assembling a tool call from streamed fragments.                                |
| `multimodal`    | `multimodal.input`               | Image, PDF, audio and video inputs to a chat model.                            |
|                 | `multimodal.output`              | The output modalities a chat call asks for.                                    |
|                 | `multimodal.image-output`        | Images a chat model returns.                                                   |
|                 | `multimodal.audio-output`        | Audio a chat model returns.                                                    |
|                 | `multimodal.image-model`         | `OpenRouterImageModel`.                                                        |
|                 | `multimodal.speech-model`        | `OpenRouterAudioSpeechModel`.                                                  |
|                 | `multimodal.transcription-model` | `OpenRouterAudioTranscriptionModel`.                                           |
| `embeddings`    | `embeddings.model`               | `OpenRouterEmbeddingModel` and `OpenRouterDocumentEmbeddingModel`.             |
|                 | `embeddings.options`             | `OpenRouterEmbeddingOptions`.                                                  |
|                 | `embeddings.response`            | Reading embedding data from a response.                                        |
| `decision`      | `decision.model`                 | `OpenRouterDecisionModel`.                                                     |
|                 | `decision.options`               | `OpenRouterDecisionOptions`.                                                   |
| `observability` | `observability.observations`     | The observations recorded for a model call.                                    |
|                 | `observability.usage`            | Token usage and cost.                                                          |
| `configuration` | `configuration.beans`            | Which beans auto-configuration creates, and when it backs off.                 |
|                 | `configuration.properties`       | Binding `spring.ai.openrouter.*` properties.                                   |
|                 | `configuration.metadata`         | The configuration metadata for those properties.                               |
|                 | `configuration.model-selection`  | The `spring.ai.model.*` selectors.                                             |
|                 | `configuration.http`             | Configuring the HTTP clients: customizers, timeouts, retry settings.           |
|                 | `configuration.observability`    | Wiring observations into the auto-configured models.                           |
|                 | `configuration.tools`            | Wiring tool calling.                                                           |
| `build-release` | `build-release.architecture`     | Guard: package rules and the suppression count.                                |
|                 | `build-release.native`           | Guard: runtime hints for native images.                                        |
|                 | `build-release.starter`          | Guard: the starter brings in everything an application needs.                  |

## Guard tests

A guard test fails when the structure of the build changes, not when the library behaves differently. It is not coverage of a behavior, and it is never overlap with a unit test. The projects under `config/gate-its` guard the quality gates themselves: each one proves that a gate still fails.
