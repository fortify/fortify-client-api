package com.fortify.util.rest.connection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.glassfish.jersey.client.ClientProperties;
import org.glassfish.jersey.media.multipart.FormDataMultiPart;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.fortify.util.rest.json.JSONList;
import com.fortify.util.rest.json.JSONMap;
import com.sun.net.httpserver.HttpServer;

import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Response;

@Timeout(10)
public class RestConnectionTest {
	private HttpServer server;
	private RestConnection connection;

	@BeforeEach
	public void startServer() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.start();
		connection = RestConnection.builder()
				.baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
				.connectionProperties(Map.of(
						ClientProperties.CONNECT_TIMEOUT, 5000,
						ClientProperties.READ_TIMEOUT, 5000))
				.build();
	}

	@AfterEach
	public void closeResources() {
		try {
			if (connection != null) {
				connection.close();
			}
		} finally {
			if (server != null) {
				server.stop(0);
			}
		}
	}

	@Test
	public void testJsonRoundTripUsesCustomMapper() {
		server.createContext("/", exchange -> {
			try {
				byte[] body = exchange.getRequestBody().readAllBytes();
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		Map<String, Object> input = Map.of(
				"text", "synthetic <&> \"value\"",
				"nested", Map.of("number", 42),
				"items", List.of(Map.of("id", 1)));
		JSONMap result = connection.executeRequest("POST", connection.getBaseResource(),
				Entity.json(input), JSONMap.class);
		assertEquals(input, result);
		assertInstanceOf(JSONMap.class, result.get("nested"));
		JSONList items = assertInstanceOf(JSONList.class, result.get("items"));
		assertInstanceOf(JSONMap.class, items.get(0));
	}

	@Test
	public void testMultipartResponse() throws Exception {
		server.createContext("/", exchange -> {
			try {
				byte[] body = ("--test-boundary\r\n"
						+ "Content-Disposition: form-data; name=\"message\"\r\n"
						+ "Content-Type: text/plain\r\n\r\n"
						+ "synthetic value\r\n"
						+ "--test-boundary--\r\n").getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type",
						"multipart/form-data; boundary=test-boundary");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			} finally {
				exchange.close();
			}
		});
		try (Response response = connection.executeRequest(
				"GET", connection.getBaseResource(), Response.class);
				FormDataMultiPart body = response.readEntity(FormDataMultiPart.class)) {
			assertEquals("synthetic value", body.getField("message").getValue());
		}
	}
}
