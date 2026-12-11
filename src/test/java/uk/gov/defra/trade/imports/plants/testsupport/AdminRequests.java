package uk.gov.defra.trade.imports.plants.testsupport;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static uk.gov.defra.trade.imports.plants.notification.NotificationController.HEADER_USER_ID;

import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

public final class AdminRequests {

  private AdminRequests() {}

  public static MockHttpServletRequestBuilder deleteAllNotifications(String traceIdHeader) {
    return delete("/notifications/all")
        .header(traceIdHeader, "trace-1")
        .header(HEADER_USER_ID, "user-1");
  }
}
