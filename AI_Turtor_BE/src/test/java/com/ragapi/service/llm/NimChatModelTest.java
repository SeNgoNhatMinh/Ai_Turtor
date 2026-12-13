package com.ragapi.service.llm;

import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NimChatModelTest {

    private HttpServer server;
    private final AtomicReference<String> sentBody = new AtomicReference<>();
    private final AtomicReference<String> sentAuth = new AtomicReference<>();

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    private NimChatModel serve(int status, String reply) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            sentBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            sentAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return new NimChatModel("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/", "test-key",
                "nvidia/nemotron-3.5-lightning-30b-a3b", Duration.ofSeconds(5), 0.2, 900);
    }

    @Test
    void thinkingIsTurnedOffAndTheAnswerAndUsageAreRead() throws Exception {
        NimChatModel model = serve(200, """
                {"choices":[{"message":{"role":"assistant","content":"Servlet là lớp Java.","reasoning_content":null},
                "finish_reason":"stop"}],"usage":{"prompt_tokens":30,"completion_tokens":12}}""");

        Response<AiMessage> response = model.generate(List.of(UserMessage.from("Servlet là gì?")));

        assertThat(response.content().text()).isEqualTo("Servlet là lớp Java.");
        assertThat(response.tokenUsage().inputTokenCount()).isEqualTo(30);
        assertThat(response.tokenUsage().outputTokenCount()).isEqualTo(12);
        assertThat(sentBody.get())
                .contains("\"chat_template_kwargs\":{\"enable_thinking\":false}")
                .contains("\"model\":\"nvidia/nemotron-3.5-lightning-30b-a3b\"")
                .contains("\"max_tokens\":900")
                .contains("\"role\":\"user\"");
        assertThat(sentAuth.get()).isEqualTo("Bearer test-key");
    }

    /** A model that spent its whole budget on reasoning returns content null: that is a failed attempt. */
    @Test
    void anAnswerWithNoContentIsAFailure() throws Exception {
        NimChatModel model = serve(200, """
                {"choices":[{"message":{"content":null,"reasoning_content":"Here's a thinking process"},
                "finish_reason":"length"}]}""");

        assertThatThrownBy(() -> model.generate(List.of(UserMessage.from("q"))))
                .hasMessageContaining("invalid provider output")
                .hasMessageContaining("finish_reason=length");
    }

    /** The status code stays in the message, so a retired model (410) or a rate limit (429) is classified. */
    @Test
    void anHttpErrorKeepsItsStatusAndBody() throws Exception {
        NimChatModel model = serve(410, "{\"status\":410,\"detail\":\"The model has reached its end of life\"}");

        assertThatThrownBy(() -> model.generate(List.of(UserMessage.from("q"))))
                .hasMessageContaining("HTTP 410")
                .hasMessageContaining("end of life");
    }
}
