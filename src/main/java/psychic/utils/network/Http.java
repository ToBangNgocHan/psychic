/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.utils.network;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import psychic.utils.other.JsonDateDeserializer;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Date;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class Http {
    static final int BAD_REQUEST = 400;

    private static final HttpClient CLIENT = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .executor(Executors.newVirtualThreadPerTaskExecutor())
        .build();

    private static final Gson GSON = new GsonBuilder()
        .registerTypeAdapter(Date.class, new JsonDateDeserializer())
        .create();

    public static class Request {
        private final HttpRequest.Builder builder;
        private Consumer<Exception> exceptionHandler = Exception::printStackTrace;

        private Request(String url) {
            try {
                this.builder = HttpRequest.newBuilder().uri(new URI(url)).header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Safari/537.36");
            } catch (URISyntaxException e) {
                throw new IllegalArgumentException(e);
            }
        }

        public Request exceptionHandler(Consumer<Exception> exceptionHandler) {
            this.exceptionHandler = exceptionHandler;
            return this;
        }

        private <T> HttpResponse<T> _sendResponse(String accept, HttpResponse.BodyHandler<T> responseBodyHandler) {
            builder.header("Accept", accept);

            HttpRequest request = builder.build();

            try {
                return CLIENT.send(request, responseBodyHandler);
            } catch (IOException | InterruptedException e) {
                exceptionHandler.accept(e);
                return new FailedHttpResponse<>(request, e);
            }
        }

        @Nullable
        private <T> T _send(String accept, HttpResponse.BodyHandler<T> responseBodyHandler) {
            HttpResponse<T> res = _sendResponse(accept, responseBodyHandler);
            return res.statusCode() == 200 ? res.body() : null;
        }

        @Nullable
        public String sendString() {
            return _send("*/*", HttpResponse.BodyHandlers.ofString());
        }

        @Nullable
        public InputStream sendInputStream() {
            return _send("*/*", HttpResponse.BodyHandlers.ofInputStream());
        }

        @Nullable
        public <T> T sendJson(Type type) {
            return _send("application/json", JsonBodyHandler.ofJson(GSON, type));
        }

        public <T> HttpResponse<T> sendJsonResponse(Type type) {
            return _sendResponse("*/*", JsonBodyHandler.ofJson(GSON, type));
        }
    }

    public static Request get(String url) {
        return new Request(url);
    }
}
