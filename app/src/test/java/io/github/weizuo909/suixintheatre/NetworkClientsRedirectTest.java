package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.Test;

public class NetworkClientsRedirectTest {
  @Test
  public void catalogFollowsCanonicalPageRedirectWithoutChangingScheme() throws Exception {
    try (MockWebServer server = new MockWebServer()) {
      server.setDispatcher(
          new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
              if ("/category/real-drama?page=1".equals(request.getPath()))
                return new MockResponse()
                    .setResponseCode(301)
                    .addHeader("Location", "/category/real-drama");
              if ("/category/real-drama".equals(request.getPath()))
                return new MockResponse().setBody("catalog data");
              return new MockResponse().setResponseCode(404);
            }
          });
      server.start();
      Request request = new Request.Builder().url(server.url("/category/real-drama?page=1")).build();
      try (Response response = NetworkClients.CATALOG.newCall(request).execute()) {
        assertEquals(200, response.code());
        assertNotNull(response.body());
        assertEquals("catalog data", response.body().string());
        assertEquals("/category/real-drama", response.request().url().encodedPath());
      }
      assertEquals(2, server.getRequestCount());
      assertFalse(NetworkClients.CATALOG.followSslRedirects());
    }
  }
}
