package com.supportplatform.whatsapp;

import com.supportplatform.message.InteractiveContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reply buttons and list messages in the Cloud API's shape, and WhatsApp's limits enforced before sending. */
class MetaInteractivePayloadTest {

    @Test
    void buttonsHaveTheCloudApiShape() {
        Map<String, Object> payload = MetaWhatsAppGateway.buttonsPayload("+2348031230001", "Pick one",
                List.of(new InteractiveContent.Button("line_nysc", "NYSC services"), new InteractiveContent.Button("agent", "Talk to a person")));

        assertThat(payload).isEqualTo(Map.of(
                "messaging_product", "whatsapp",
                "recipient_type", "individual",
                "to", "+2348031230001",
                "type", "interactive",
                "interactive", Map.of(
                        "type", "button",
                        "body", Map.of("text", "Pick one"),
                        "action", Map.of("buttons", List.of(
                                Map.of("type", "reply", "reply", Map.of("id", "line_nysc", "title", "NYSC services")),
                                Map.of("type", "reply", "reply", Map.of("id", "agent", "title", "Talk to a person")))))));
    }

    @Test
    void listRowsOmitAnEmptyDescription() {
        InteractiveContent.ListMessage list = new InteractiveContent.ListMessage("Choose a state", List.of(
                new InteractiveContent.Section("States we cover", List.of(
                        new InteractiveContent.Row("loc_price_1", "Oyo", "₦60,000"),
                        new InteractiveContent.Row("loc_price_2", "Lagos", null)))));

        Map<String, Object> payload = MetaWhatsAppGateway.listPayload("+2348031230001", "Which state?", list);

        assertThat(payload.get("interactive")).isEqualTo(Map.of(
                "type", "list",
                "body", Map.of("text", "Which state?"),
                "action", Map.of("button", "Choose a state", "sections", List.of(Map.of(
                        "title", "States we cover",
                        "rows", List.of(
                                Map.of("id", "loc_price_1", "title", "Oyo", "description", "₦60,000"),
                                Map.of("id", "loc_price_2", "title", "Lagos")))))));
    }

    @Test
    void whatsappsLimitsAreCheckedBeforeAnythingIsSent() {
        InteractiveContent.Button b = new InteractiveContent.Button("a", "A");
        assertThatThrownBy(() -> InteractiveContent.ofButtons(List.of(b, b, b, b))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InteractiveContent.Button("a", "A title that is far too long")).isInstanceOf(IllegalArgumentException.class);
        List<InteractiveContent.Row> eleven = java.util.stream.IntStream.range(0, 11)
                .mapToObj(i -> new InteractiveContent.Row("r" + i, "Row " + i, null)).toList();
        assertThatThrownBy(() -> InteractiveContent.ofList("Pick", List.of(new InteractiveContent.Section("All", eleven))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
