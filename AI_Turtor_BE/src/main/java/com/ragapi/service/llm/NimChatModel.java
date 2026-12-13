package com.ragapi.service.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageType;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * An OpenAI-compatible chat client for NVIDIA NIM that turns the model's thinking off.
 * <p>
 * Nemotron 3.5 models (lightning-30b, super-vl-120b) think by default and can spend the whole
 * output budget on reasoning, so the answer comes back empty. The switch is the request field
 * {@code chat_template_kwargs.enable_thinking}, which the langchain4j 0.32 OpenAI client cannot
 * send, and "/no_think" in the prompt does not work. Models without a thinking template ignore it.
 * <p>
 * An HTTP error keeps its status code and body in the exception message, so
 * LlmProviderChain classifies 401, 410 and 429 the same way as for the other providers.
 */
final class NimChatModel implements ChatLanguageModel {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int ERROR_BODY_CHARS = 600;

    private final HttpClient http;
    private final URI endpoint;
    private final String apiKey;
    private final String model;
    private final Duration timeout;
    private final double temperature;
    private final int maxTokens;

    NimChatModel(String baseUrl, String apiKey, String model, Duration timeout, double temperature, int maxTokens) {
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        this.endpoint = URI.create(baseUrl.replaceAll("/+$", "") + "/chat/completions");
        this.apiKey = apiKey;
        this.model = model;
        this.timeout = timeout;
        this.temperature = temperature;
        this.maxTokens = maxTokens;
    }

    @Override
    public Response<AiMessage> generate(List<ChatMessage> messages) {
        String body = requestBody(messages);
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(timeout)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("NVIDIA NIM request interrupted (timeout)", interrupted);
        } catch (IOException error) {
            throw new RuntimeException(error);
        }
        if (response.statusCode() / 100 != 2) {
            String text = response.body() == null ? "" : response.body();
            throw new RuntimeException("NVIDIA NIM HTTP " + response.statusCode() + ": "
                    + text.substring(0, Math.min(ERROR_BODY_CHARS, text.length())));
        }
        return parse(response.body());
    }

    String requestBody(List<ChatMessage> messages) {
        ObjectNode body = JSON.createObjectNode();
        body.put("model", model);
        body.put("temperature", temperature);
        body.put("max_tokens", maxTokens);
        ArrayNode list = body.putArray("messages");
        for (ChatMessage message : messages) {
            ObjectNode node = list.addObject();
            node.put("role", role(message.type()));
            node.put("content", message.text());
        }
        body.putObject("chat_template_kwargs").put("enable_thinking", false);
        return body.toString();
    }

    static Response<AiMessage> parse(String body) {
        JsonNode root;
        try {
            root = JSON.readTree(body == null ? "" : body);
        } catch (IOException error) {
            throw new RuntimeException("invalid provider output: not JSON", error);
        }
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        if (!content.isTextual() || content.asText().isBlank()) {
            throw new RuntimeException("invalid provider output: empty content, finish_reason="
                    + root.path("choices").path(0).path("finish_reason").asText("?"));
        }
        JsonNode usage = root.path("usage");
        TokenUsage tokens = usage.isObject()
                ? new TokenUsage(usage.path("prompt_tokens").asInt(), usage.path("completion_tokens").asInt())
                : null;
        return Response.from(AiMessage.from(content.asText()), tokens);
    }

    private static String role(ChatMessageType type) {
        return switch (type) {
            case SYSTEM -> "system";
            case AI -> "assistant";
            default -> "user";
        };
    }
}
