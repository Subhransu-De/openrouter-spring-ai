# Decisions

`OpenRouterDecisionModel` implements Spring AI's `DecisionModel` with OpenRouter's [Decisions API](https://openrouter.ai/docs/guides/features/decisions). It is opt-in: set `spring.ai.model.decision=openrouter` and a decision model, such as `spring.ai.openrouter.decision.model=typesafe/jev-1.14`. To list the decision models, query `https://openrouter.ai/api/v1/models?output_modalities=decisions`.

The examples use an injected `DecisionModel decisionModel`.

## Yes or no

The answer is the probability of yes. Pick the threshold that fits the decision.

```java
DecisionResponse response =
    decisionModel.call(ticket, Map.of("urgent", YesNoQuestion.of("Is this ticket urgent?")));
boolean urgent = response.getYesNo("urgent").isYes(0.8);
```

## Several questions at once

One call answers all questions about the same input, in the order they were added.

```java
DecisionResponse response =
    decisionModel.call(
        DecisionPrompt.builder()
            .text(ticket)
            .question(
                "refund",
                YesNoQuestion.builder()
                    .text("Is the customer asking for a refund?")
                    .whenYes("Asks for money back")
                    .build())
            .question(
                "team",
                ChoiceQuestion.builder()
                    .text("Which team should handle this ticket?")
                    .option("billing", "Invoices, charges and refunds")
                    .option("technical", "Bugs, outages and integrations")
                    .option("sales")
                    .build())
            .question("urgency", ScoreQuestion.of("How urgent is this?", "Low", "Medium", "High"))
            .build());
String team = response.getChoice("team").getValue();
Map<String, Double> split = response.getChoice("team").getProbabilities();
int urgency = response.getScore("urgency").getNearestLevel();
```

## Refusals

A provider can decline one question and answer the others. A refusal is not a "no", so fail closed when the decision gates something sensitive.

```java
if (response.getAnswer("urgent") instanceof YesNoAnswer answer) {
  boolean urgent = answer.isYes();
} else {
  // Refused: route the ticket to a person.
}
```

## Fields, conversations and media

Fields are sent as a JSON object in field order, and a conversation as its messages with their tool calls and results. Images, audio, video and PDFs go in a content input.

```java
Map<String, Object> fields = new LinkedHashMap<>();
fields.put("customer_tier", "enterprise");
fields.put("ticket", ticket);
decisionModel.call(DecisionInput.fields(fields), questions);

List<Message> conversation =
    List.of(new UserMessage("My brakes grind."), new AssistantMessage("Book a brake inspection."));
decisionModel.call(DecisionInput.conversation(conversation), questions);

decisionModel.call(
    DecisionInput.content(
        TextPart.of("Photo from the vehicle inspection:"),
        MediaPart.of(new Media(MimeTypeUtils.IMAGE_JPEG, new FileSystemResource("bumper.jpg")))),
    questions);
```

## Decision options

Choose the model, provider routing and observability fields for one request.

```java
DecisionResponse response =
    decisionModel.call(
        DecisionPrompt.builder()
            .text(ticket)
            .question("urgent", YesNoQuestion.of("Is this ticket urgent?"))
            .options(
                OpenRouterDecisionOptions.builder()
                    .model("liquid/d1.2")
                    .provider(OpenRouterProviderPreferences.builder().dataCollection("deny").build())
                    .sessionId("ticket-4711")
                    .build())
            .build());
```

### All decision options

Set them per request with `OpenRouterDecisionOptions.builder()`, or as defaults under `spring.ai.openrouter.decision`, in kebab case: `sessionId` is `session-id`.

| Option      | What it sets                                                         |
| ----------- | -------------------------------------------------------------------- |
| `model`     | Decision model id, such as `typesafe/jev-1.14`                       |
| `provider`  | [Provider routing](chat.md#provider-routing) preferences             |
| `user`      | End-user identifier for OpenRouter's analytics and rate limits       |
| `sessionId` | Groups related requests in OpenRouter's logs, at most 256 characters |
| `trace`     | [Trace fields](chat.md#sessions-and-traces) for observability        |

## Other question types

Spring AI has yes or no, choice and score questions. Ask OpenRouter's other types with an injected `OpenRouterApi`.

```java
DecisionsRequest request =
    new DecisionsRequest(
        "cloudflare/clairic",
        "Invoice INV-2291, issued 2 September, net 30.",
        Map.of(
            "due_date",
            new DecisionsRequest.Question("extract_date", "When is the invoice due?", null)),
        null, null, null, null,
        null, // assets, images that the state refers to by key
        "2026-10-28"); // reference_date, the year for dates written without one
DecisionsResponse.Answer answer = openRouterApi.decisions(request).answers().get("due_date");
Object dueDate = answer.extensions().get("value");
```

## Usage and cost

```java
OpenRouterUsage usage = OpenRouterUsage.from(response);
Double cost = usage.getCost();
```

## Good to know

- **Question types:** a `YesNoQuestion` is sent as a `noul`, with `whenYes` and `whenNo` as its `true` and `false` criteria. A `ChoiceQuestion` is sent as a `choice`, with each option's description, or `null` when it has none. A `ScoreQuestion` is sent as a `score` with its levels from the lowest, each as its label, or as a `label` and `description` object.
- **Other question types:** OpenRouter's `box`, `multi_choice`, `extract_*` and `multi_extract_*` questions have no Spring AI question type, so `DecisionModel` cannot ask them. Ask them with [`OpenRouterApi`](#other-question-types).
- **Answers that do not fit:** a missing or extra answer, an answer of another type than its question, a value outside the options, levels or probability range, or a null probability fails with `OpenRouterProtocolException`. It is never read as a verdict.
- **Yes or no confidence:** some providers send a `confidence` with a `noul` answer. Spring AI's `YesNoAnswer` holds only the probability, so the confidence is not kept.
- **Inputs:** media goes only in a content input, at the top level of the state, with the same formats as chat: images as `image_url`, `audio/wav` and `audio/mpeg` as `input_audio`, video as `video_url` and PDFs as `file`. Which media a model reads depends on its provider; see OpenRouter's [compatibility table](https://openrouter.ai/docs/guides/community/multimodal-decisions#what-each-endpoint-accepts). Images nested in the state, which only some providers read, and the `assets` map are sent only by `OpenRouterApi`. Fields and conversations must be text. Reasoning parts of a conversation are left out.
- **Metadata:** the response id, model and usage are in `response.getMetadata()`, and the upstream provider name is under `OpenRouterMetadata.PROVIDER`.
- **Observations:** calls are observed with Spring AI's decision observation, so the standard `gen_ai.client.operation` and token usage meters apply.
