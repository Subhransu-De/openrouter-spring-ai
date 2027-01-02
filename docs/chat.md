# Chat

`OpenRouterChatModel` implements Spring AI's `ChatModel`, with streaming. Boot creates it when `spring.ai.model.chat` is `openrouter` or unset, and `ChatClient` uses it.

The examples use an injected `ChatClient chatClient`. [Getting started](getting-started.md#chat-client) shows how to build it.

## Text

### Text generation

One blocking call.

```java
String answer = chatClient.prompt().user("Say hello.").call().content();
```

### Streaming

Text arrives as server-sent events.

```java
Flux<String> tokens = chatClient.prompt().user("Tell a short story.").stream().content();
```

Each chunk holds partial reasoning, text and tool-call parts with a part index, and only its own metadata. Spring AI's `MessageAggregator` rebuilds the message that `call()` returns, metadata included. A partial `ToolCallPart` is not a tool call; the complete call follows once, at the same index. In Chat Completions mode streamed media stays on its chunk, as in Spring AI's OpenAI model, so the aggregated message has none.

### Per-request options

Unset fields keep the defaults. [Options](#options) lists all of them.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(OpenRouterChatOptions.builder().temperature(0.0).maxCompletionTokens(200))
        .call()
        .content();
```

### Structured output

Typed records, with the JSON schema that Spring AI derives from the record.

```java
record Answer(String answer) {}

Answer answer =
    chatClient
        .prompt()
        .user("What is the capital of Norway?")
        .call()
        .entity(Answer.class, spec -> spec.useProviderStructuredOutput());
```

For a schema of your own, set `responseFormat`.

```java
Answer answer =
    chatClient
        .prompt()
        .user("What is the capital of Norway?")
        .options(
            OpenRouterChatOptions.builder()
                .responseFormat(
                    OpenRouterResponseFormat.jsonSchema(
                        """
                        {"type":"object",
                         "properties":{"answer":{"type":"string"}},
                         "required":["answer"],
                         "additionalProperties":false}\
                        """)))
        .call()
        .entity(Answer.class);
```

Chat Completions also takes `OpenRouterResponseFormat.grammar(...)` and `python()`, for providers that support them.

### Reasoning

Reasoning is a `ReasoningPart` of the assistant message, in order with the text and tool calls.

```java
ChatResponse response =
    chatClient
        .prompt()
        .user("Plan a three-step migration.")
        .options(
            OpenRouterChatOptions.builder()
                .reasoning(
                    OpenRouterReasoningOptions.builder()
                        .effort(OpenRouterReasoningEffort.MEDIUM)
                        .build()))
        .call()
        .chatResponse();
String thinking =
    response.getResult().getOutput().getReasoning().stream()
        .map(part -> part.text() != null ? part.text() : part.summary())
        .filter(Objects::nonNull)
        .collect(Collectors.joining());
```

`effort` is `none`, `minimal`, `low`, `medium`, `high`, `xhigh` or `max`. Set `maxTokens` instead for a token budget; both together are rejected. `exclude` leaves the reasoning out of the reply, and `enabled` turns it on with the model's defaults. The builder also has `summary` for the detail of a summary, `mode` for models with a `pro` mode, and `context` for the turns whose reasoning the model sees again.

Responses reasoning models often return only a summary, so the example falls back to `summary()`.

Send the assistant message back as it is, for example through Spring AI session memory, and the library replays the reasoning unchanged, signatures and encrypted entries included. Anthropic and Gemini models need this for tool loops.

Reasoning that another provider signed is not replayed, as in Spring AI's OpenAI models. In Chat Completions mode, unsigned reasoning text from anywhere is sent as `reasoning`. Responses mode only replays reasoning that it produced.

## Tools

### Tool calling

Spring AI runs the tool loop.

```java
class Weather {

  @Tool(description = "Current temperature in a city")
  String temperature(String city) {
    return "21 C in " + city;
  }
}

String answer =
    chatClient.prompt().user("How warm is it in Oslo?").tools(new Weather()).call().content();
```

### Strict tools

Checks each tool schema before the request.

```java
String answer =
    chatClient
        .prompt()
        .user("How warm is it in Oslo?")
        .tools(new Weather())
        .options(OpenRouterChatOptions.builder().toolStrict(true))
        .call()
        .content();
```

### Server tools

Tools that OpenRouter runs itself, such as [web search](https://openrouter.ai/docs/guides/features/server-tools/web-search). They work in both request modes and next to your own tools.

```java
AssistantMessage reply =
    chatClient
        .prompt()
        .user("What did Norway announce today?")
        .options(
            OpenRouterChatOptions.builder()
                .serverTools(
                    List.of(
                        new OpenRouterServerTool("openrouter:web_search", Map.of("max_results", 3)),
                        OpenRouterServerTool.of("openrouter:datetime"))))
        .call()
        .chatResponse()
        .getResult()
        .getOutput();
String answer = reply.getText();
List<?> sources =
    reply.getMetadata().get(OpenRouterMetadata.MESSAGE_EXTENSIONS) instanceof Map<?, ?> fields
            && fields.get("annotations") instanceof List<?> annotations
        ? annotations
        : List.of();
```

In Chat Completions mode the sources of a web search are `url_citation` annotations, each with the `url` and `title` of a page. The parameters are the tool's own settings by wire name. Set them in YAML or Java: a properties file sends a number as a string, and Boot binds a list as a map. OpenRouter charges for some server tools on top of the tokens. To force one in Chat Completions, set `toolChoice(Map.of("type", "openrouter:web_search"))`.

## Request mode and sampling

### Responses mode (experimental)

Sends to the /responses endpoint.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(OpenRouterChatOptions.builder().requestMode(OpenRouterRequestMode.RESPONSES))
        .call()
        .content();
```

Each output item becomes one part, in order, so an assistant message replays its reasoning, messages and tool calls verbatim. Server-side items, such as a web search call, are kept as an `UnknownPart` and replayed too. A text or tool call part that you edit replays with its new value. Generated images are not replayed, as in Spring AI's OpenAI model.

### Log probabilities

Each token's log probability and its alternatives.

```java
ChatResponse response =
    chatClient
        .prompt()
        .user("Answer yes or no.")
        .options(OpenRouterChatOptions.builder().logprobs(true).topLogprobs(3))
        .call()
        .chatResponse();
List<OpenRouterLogprobs.Token> tokens =
    OpenRouterLogprobs.from(response.getResult().getOutput())
        .map(OpenRouterLogprobs::content)
        .orElse(List.of()); // empty when the provider sent none
```

A streamed chunk holds only its own tokens; read all of them from the message Spring AI's `MessageAggregator` builds.

### Predicted output

Faster edits when most of the answer is known.

```java
String code = "int count = 0;\ncount++;\n";
String edited =
    chatClient
        .prompt()
        .user("Rename the variable count to total:\n" + code)
        .options(OpenRouterChatOptions.builder().prediction(code))
        .call()
        .content();
```

## Routing

### Model fallbacks

Tried in order when one fails.

```java
String answer =
    chatClient
        .prompt()
        .user("Summarize this ticket.")
        .options(OpenRouterChatOptions.builder().models(List.of("openai/gpt-oss-20b")))
        .call()
        .content();
```

### Provider routing

Pick, order and sort providers.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(
            OpenRouterChatOptions.builder()
                .provider(
                    OpenRouterProviderPreferences.builder()
                        .sort(OpenRouterProviderSort.THROUGHPUT)
                        .build()))
        .call()
        .content();
```

| Preference          | What it sets                                                          |
| ------------------- | --------------------------------------------------------------------- |
| `order`             | Provider slugs to try first, in this order                            |
| `ignore`            | Provider slugs never to use                                           |
| `allowFallbacks`    | Whether other providers may answer when the preferred ones cannot     |
| `requireParameters` | Whether to use only providers that support every field of the request |
| `dataCollection`    | `allow` or `deny` providers that store or train on the data           |
| `quantizations`     | Accepted quantization levels, such as `fp8`                           |
| `sort`              | `price`, `throughput`, `latency` or `exacto`                          |

The property is `spring.ai.openrouter.chat.provider`, with kebab case names such as `allow-fallbacks`. A per-request `provider` replaces the default `provider` object as a whole, while `providerExtraBody` merges by key; to change one field without dropping default restrictions such as `dataCollection` or `allowFallbacks`, start from `defaults.getProvider().mutate()` (for example `defaults.getProvider().mutate().sort(OpenRouterProviderSort.LATENCY).build()`). Set the other provider fields, such as zero data retention, an allowlist or a price cap in USD per million tokens, with `providerExtraBody`.

```java
OpenRouterChatOptions.builder()
    .providerExtraBody(
        Map.of(
            "zdr", true,
            "only", List.of("anthropic", "google-vertex"),
            "max_price", Map.of("prompt", 3, "completion", 15)));
```

### Service tier

Trade speed for price.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(OpenRouterChatOptions.builder().serviceTier(OpenRouterServiceTier.FLEX))
        .call()
        .content();
```

### Sessions and traces

Keep a conversation on one provider.

```java
String answer =
    chatClient
        .prompt()
        .user(question)
        .options(
            OpenRouterChatOptions.builder()
                .sessionId(conversationId)
                .trace(OpenRouterTrace.builder().traceId(runId).build()))
        .call()
        .content();
```

A trace has `traceId`, `traceName`, `spanName`, `generationName`, `parentSpanId`, and `metadata` for your own keys. The other models take `sessionId` and `trace` too.

`sessionId` only groups requests at OpenRouter. To keep the history, use Spring AI's [session memory](https://docs.spring.io/spring-ai/reference/api/session.html) from `spring-ai-session-advisor`. It stores the message parts, so reasoning replays on the next turn.

```java
ChatClient chatClient =
    ChatClient.builder(chatModel)
        .defaultAdvisors(SessionAdvisors.builder(sessionService).build())
        .build();
String answer =
    chatClient
        .prompt()
        .user(question)
        .advisors(SessionAdvisors.session(conversationId))
        .call()
        .content();
```

### Attribution headers

Your app on OpenRouter rankings.

```yaml
spring:
  ai:
    openrouter:
      app:
        http-referer: https://example.com
        title: Example app
```

### Custom headers

HTTP headers for chat requests, in both request modes, in calls and streams.

```yaml
spring:
  ai:
    openrouter:
      chat:
        custom-headers:
          X-Tenant: acme
```

```java
String answer = chatClient.prompt().user(question)
    .options(OpenRouterChatOptions.builder().customHeaders(Map.of("X-Request-Tag", runId)))
    .call()
    .content();
```

A request header replaces a default header of the same name, ignoring case. The headers that the client sets itself are rejected: `Authorization`, `Content-Type`, `Accept`, `HTTP-Referer`, `X-OpenRouter-Title`, `X-Title` and `X-OpenRouter-Categories`. A value must be visible ASCII, with spaces or tabs only between characters, so one copied with a trailing newline fails when the options are built. HTTP error details redact header values of eight or more characters. Only chat takes custom headers; for headers on every request of every model, use an `OpenRouterRestClientCustomizer` and an `OpenRouterWebClientCustomizer` (see [HTTP customization](production.md#http-customization)).

## Inputs

### Image input

Needs a model that reads images.

```java
UserMessage message =
    UserMessage.builder()
        .text("What is in this image?")
        .media(
            Media.builder()
                .mimeType(MimeTypeUtils.IMAGE_PNG)
                .data(URI.create("https://example.com/cat.png"))
                .build())
        .build();
String answer =
    chatClient
        .prompt()
        .messages(message)
        .options(OpenRouterChatOptions.builder().model("google/gemini-2.5-flash"))
        .call()
        .content();
```

### PDF input

A URL, bytes or a data URL.

```java
UserMessage message =
    UserMessage.builder()
        .text("Summarize the attached document.")
        .media(
            Media.builder()
                .mimeType(MimeTypeUtils.parseMimeType("application/pdf"))
                .data(URI.create("https://example.com/report.pdf"))
                .build())
        .build();
String summary =
    chatClient
        .prompt()
        .messages(message)
        .options(OpenRouterChatOptions.builder().model("google/gemini-2.5-flash"))
        .call()
        .content();
```

### Audio input

Bytes or a data URL; remote URLs are rejected.

```java
UserMessage message =
    UserMessage.builder()
        .text("Transcribe this clip.")
        .media(
            Media.builder()
                .mimeType(MimeTypeUtils.parseMimeType("audio/wav"))
                .data(Files.readAllBytes(Path.of("clip.wav")))
                .build())
        .build();
String transcript =
    chatClient
        .prompt()
        .messages(message)
        .options(OpenRouterChatOptions.builder().model("google/gemini-2.5-flash"))
        .call()
        .content();
```

### Video input

URL support depends on the provider.

```java
UserMessage message =
    UserMessage.builder()
        .text("What happens in this video?")
        .media(
            Media.builder()
                .mimeType(MimeTypeUtils.parseMimeType("video/mp4"))
                .data(URI.create("https://example.com/clip.mp4"))
                .build())
        .build();
String answer =
    chatClient
        .prompt()
        .messages(message)
        .options(OpenRouterChatOptions.builder().model("google/gemini-2.5-flash"))
        .call()
        .content();
```

## Image and audio output

### Images from a chat model

Images next to text in a reply.

```java
ChatResponse response =
    chatClient
        .prompt()
        .user("Draw a lighthouse at dusk.")
        .options(
            OpenRouterChatOptions.builder()
                .model("google/gemini-2.5-flash-image")
                .modalities(OpenRouterModality.IMAGE, OpenRouterModality.TEXT))
        .call()
        .chatResponse();
for (Media image : response.getResult().getOutput().getMedia()) {
  byte[] png = OpenRouterMedia.bytes(image);
}
```

### Audio output

Streaming only.

```java
Flux<ChatResponse> stream =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(
            OpenRouterChatOptions.builder()
                .model("openai/gpt-audio-mini")
                .modalities(OpenRouterModality.TEXT, OpenRouterModality.AUDIO)
                .audio(new OpenRouterAudioOptions("alloy", "pcm16")))
        .stream()
        .chatResponse();
stream.subscribe(
    response ->
        response
            .getResults()
            .forEach(
                result ->
                    result
                        .getOutput()
                        .getMedia()
                        .forEach(
                            media -> {
                              byte[] audio = OpenRouterMedia.bytes(media);
                            })));
```

## Caching, usage and low-level

### Prompt cache breakpoint

Cache a stable prompt prefix. Chat Completions only.

```java
String reference = "Reference material to reuse.\n";
UserMessage message =
    UserMessage.builder()
        .text(reference + "Answer this turn's question.")
        .metadata(
            Map.of(
                OpenRouterCacheBreakpoint.METADATA_KEY,
                List.of(new OpenRouterCacheBreakpoint(reference.length()))))
        .build();
String answer = chatClient.prompt().messages(message).call().content();
```

### Prompt cache options

Explicit caching and a 12-hour lifetime on OpenAI models.

```java
String answer =
    chatClient
        .prompt()
        .messages(message) // carries an OpenRouterCacheBreakpoint
        .options(
            OpenRouterChatOptions.builder()
                .promptCacheKey("example-app")
                .promptCacheOptions(
                    OpenRouterPromptCacheOptions.explicit(OpenRouterPromptCacheOptions.TTL_12_HOURS)))
        .call()
        .content();
```

### Usage and cost

Credits charged, tokens used.

```java
ChatResponse response = chatClient.prompt().user("Say hello.").call().chatResponse();
OpenRouterUsage usage = OpenRouterUsage.from(response);
Double cost = usage.getCost(); // null when not reported
```

### Extra request fields

Any OpenRouter field without a typed option, in both request modes. This turns off context compression, which OpenRouter applies by default to models with a context of 8,192 tokens or less.

```java
String answer =
    chatClient
        .prompt()
        .user("Say hello.")
        .options(
            OpenRouterChatOptions.builder()
                .extraBody(
                    Map.of(
                        "plugins",
                        List.of(Map.of("id", "context-compression", "enabled", false)))))
        .call()
        .content();
```

`providerExtraBody` does the same inside the `provider` object, for fields such as `only`, `zdr`, `tee` and `options`. A field that has a typed option, such as `model`, `tools` or `stop`, is rejected, so nothing is replaced silently. For compatibility, `logprobs`, `top_logprobs`, `logit_bias`, `verbosity`, `prompt_cache_key` and the provider's `sort` are accepted as long as the typed option is not set too; `logprobs`, `logit_bias` and `verbosity` only in Chat Completions. The values are sent as they are, and OpenRouter validates them.

Both maps are also Boot properties, `spring.ai.openrouter.chat.extra-body` and `provider-extra-body`. As with Spring AI's OpenAI `extra-body`, Boot binds a list inside such a map as a map keyed by index, so set a field that contains a list, such as `plugins`, in Java. `provider-extra-body.only` is the one list that works as a property. YAML keeps numbers and booleans, and a properties file gives strings.

### Low-level request

Inject OpenRouterApi; no Spring AI types.

```java
ChatCompletionRequest request =
    ChatCompletionRequest.builder()
        .model("openai/gpt-oss-120b")
        .messages(List.of(new ChatMessage("user", "Say hello.", null, null, null)))
        .build();
ChatCompletionResponse response = openRouterApi.chatCompletion(request);
```

## Options

Every option of `OpenRouterChatOptions`. Set it per request with the builder, or as a default under `spring.ai.openrouter.chat`, in kebab case: `topP` is `top-p`. `stopSequences` is the property `stop`. `prediction`, `toolCallbacks` and `toolContext` have no property. An unset option is not sent, so the model's own default applies.

**Model and routing**

| Option        | What it sets                                                                                         |
| ------------- | ---------------------------------------------------------------------------------------------------- |
| `model`       | Model id, such as `openai/gpt-oss-120b`                                                              |
| `models`      | [Fallback models](#model-fallbacks), tried in order                                                  |
| `provider`    | [Provider routing](#provider-routing) preferences                                                    |
| `serviceTier` | [Service tier](#service-tier): `AUTO`, `DEFAULT`, `FLEX`, `PRIORITY`, `FAST`, `SCALE` or `ULTRAFAST` |
| `requestMode` | Endpoint: `CHAT_COMPLETIONS`, the default, or [`RESPONSES`](#responses-mode-experimental)            |
| `route`       | Routing strategy, which OpenRouter has deprecated                                                    |

**Length and sampling**

| Option                | What it sets                                                                                      |
| --------------------- | ------------------------------------------------------------------------------------------------- |
| `maxCompletionTokens` | Largest number of tokens to generate                                                              |
| `maxTokens`           | The older name of the same limit. Responses mode sends only one and prefers `maxCompletionTokens` |
| `temperature`         | Randomness, from 0 to 2                                                                           |
| `topP`                | Share of the probability mass to sample from, from 0 to 1                                         |
| `topK`                | Number of most likely tokens to sample from                                                       |
| `minP`                | Lowest probability, relative to the most likely token. Chat Completions only                      |
| `topA`                | Lowest probability, based on that of the most likely token. Chat Completions only                 |
| `frequencyPenalty`    | Penalty that grows with each repetition of a token, from -2 to 2                                  |
| `presencePenalty`     | Penalty for a token that was already used, from -2 to 2                                           |
| `repetitionPenalty`   | Penalty for repeated tokens; 1 means none. Chat Completions only                                  |
| `stopSequences`       | Up to 4 strings that end the reply                                                                |
| `seed`                | Seed for repeatable replies, where the provider supports it. Chat Completions only                |
| `logitBias`           | Bias from -100 to 100 by token id. Chat Completions only                                          |
| `verbosity`           | Length and detail of the reply: `low`, `medium`, `high`, `xhigh` or `max`                         |

**Output**

| Option                    | What it sets                                                                                                                           |
| ------------------------- | -------------------------------------------------------------------------------------------------------------------------------------- |
| `responseFormat`          | Text, JSON object, [JSON schema](#structured-output), grammar or Python. The last two are Chat Completions only                        |
| `outputSchema`            | JSON schema as text. It wins over `responseFormat`. `entity(Answer.class, spec -> spec.useProviderStructuredOutput())` sets it for you |
| `reasoning`               | [Reasoning](#reasoning) settings                                                                                                       |
| `modalities`              | Kinds of output: `text`, `image` and `audio`                                                                                           |
| `imageConfig`             | Settings for [images from a chat model](#images-from-a-chat-model) by wire name, such as `aspect_ratio`                                |
| `audio`                   | Voice and format of [audio output](#audio-output). Chat Completions only                                                               |
| `logprobs`, `topLogprobs` | [Log probabilities](#log-probabilities) and up to 20 alternatives for each token. `logprobs` is Chat Completions only                  |
| `prediction`              | [Predicted output](#predicted-output). Chat Completions only                                                                           |

**Tools**

| Option                         | What it sets                                                                                                     |
| ------------------------------ | ---------------------------------------------------------------------------------------------------------------- |
| `toolCallbacks`, `toolContext` | Your [tools](#tool-calling) and the values that they receive                                                     |
| `serverTools`                  | [Server tools](#server-tools) that OpenRouter runs                                                               |
| `toolChoice`                   | `auto`, `none` or `required`, or one named tool, which only Java can set. A server tool only in Chat Completions |
| `toolStrict`                   | [Strict schemas](#strict-tools) for all function tools                                                           |
| `parallelToolCalls`            | Whether the model may ask for several tool calls at once                                                         |

**Caching, tracking and extras**

| Option                                 | What it sets                                                      |
| -------------------------------------- | ----------------------------------------------------------------- |
| `promptCacheKey`, `promptCacheOptions` | [Prompt cache](#prompt-cache-options) grouping and controls       |
| `includeUsage`                         | Asks for [usage and cost](#usage-and-cost). Chat Completions only |
| `user`                                 | End-user identifier for OpenRouter                                |
| `sessionId`, `trace`                   | [Sessions and traces](#sessions-and-traces)                       |
| `metadata`                             | Up to 16 key and value pairs to attach to the request             |
| `extraBody`, `providerExtraBody`       | [Fields without an option](#extra-request-fields)                 |
| `customHeaders`                        | [HTTP headers](#custom-headers)                                   |

An option that is Chat Completions only makes a Responses request fail before it is sent.

## Good to know

- **Request modes:** use Chat Completions, the default. Responses is experimental, and an option that it does not support fails before the request.
- **Strict tools:** the library checks a strict schema and never rewrites it. Keep every parameter required, and write an optional value as a nullable type.
- **Tool failures:** a custom `ToolCallingManager` bean must be built with `OpenRouterToolCallingManagers.withFailurePolicy(...)`, or startup fails:

  ```java
  @Bean
  ToolCallingManager toolCallingManager(ObservationRegistry observations) {
    return OpenRouterToolCallingManagers.withFailurePolicy(
        new OpenRouterToolExecutionExceptionProcessor(observations),
        builder -> builder.observationRegistry(observations));
  }
  ```

- **Prompt cache options:** only OpenAI models that support explicit prompt caching accept `promptCacheOptions`. Other OpenAI models reject the request with HTTP 400.
- **Audio output:** only streaming Chat Completions returns audio. PCM bytes are raw audio, not a WAV file.
- **Refusals:** a refusal comes with an ordinary `stop` finish reason, so the library reports its finish reason category as `FILTERED`.

Errors, retries, timeouts and cost are on the [Production](production.md) page.
