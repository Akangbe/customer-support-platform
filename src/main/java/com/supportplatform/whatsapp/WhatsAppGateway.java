package com.supportplatform.whatsapp;

import com.supportplatform.message.InteractiveContent;

import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * The boundary interface (whatsapp-integration.md §10, Rule 4). This is
 * the only shape any other module is allowed to depend on for sending —
 * {@link MetaWhatsAppGateway} is the only class permitted to import a
 * Meta HTTP/JSON shape.
 */
public interface WhatsAppGateway {

    SendResult sendText(WhatsAppConnection connection, String toPhone, String body);

    /**
     * @param params          body-component substitutions, in order; empty for a template with no variables
     * @param buttonUrlParam  the suffix for a template's dynamic URL button, or {@code null} if it has none
     */
    SendResult sendTemplate(WhatsAppConnection connection, String toPhone, String templateName,
                             String languageCode, List<String> params, String buttonUrlParam);

    /**
     * As {@link #sendTemplate}, for a template whose text header has its own
     * positional placeholder ({@code {{1}}}).
     *
     * @param headerParams  header-component substitutions, in order, at least one entry
     */
    SendResult sendTemplateWithHeader(WhatsAppConnection connection, String toPhone, String templateName,
                                       String languageCode, List<String> headerParams, List<String> params,
                                       String buttonUrlParam);

    /**
     * For a template created with named placeholders ({@code {{variable}}}),
     * which Meta refuses to fill positionally.
     *
     * @param namedParams     placeholder name to value, at least one entry
     * @param buttonUrlParam  as for {@link #sendTemplate}
     */
    SendResult sendNamedTemplate(WhatsAppConnection connection, String toPhone, String templateName,
                                  String languageCode, Map<String, String> namedParams, String buttonUrlParam);

    /**
     * A message with up to three reply buttons. The customer's tap comes back
     * as an inbound {@code interactive.button_reply} carrying the button's id.
     */
    SendResult sendButtons(WhatsAppConnection connection, String toPhone, String body, List<InteractiveContent.Button> buttons);

    /**
     * A message with a button that opens a list of up to ten rows. The tap
     * comes back as an inbound {@code interactive.list_reply} with the row id.
     */
    SendResult sendList(WhatsAppConnection connection, String toPhone, String body, InteractiveContent.ListMessage list);

    /** Link-based, not upload-first (ADR-020) — {@code link} is a short-lived presigned storage URL Meta fetches itself. {@code fileName} is what the customer sees on a document; the other types show none. */
    SendResult sendMedia(WhatsAppConnection connection, String toPhone, String mediaType, URI link, String caption,
                         String fileName);

    /** Two Meta calls under the hood (resolve a temporary download URL, then fetch it) — storage-domain.md §6. */
    DownloadedMedia downloadMedia(WhatsAppConnection connection, String mediaId);

    /**
     * Exchanges an Embedded Signup authorization {@code code} for a Business
     * Integration System User access token, server-side (the app secret
     * never reaches the frontend) — ADR-011 Phase C. No {@link WhatsAppConnection}
     * param: none exists yet at this point in the flow.
     */
    OAuthExchangeResult exchangeCodeForToken(String code);

    /**
     * {@code POST /{waba-id}/subscribed_apps} — starts webhook delivery for
     * a newly authorized WABA. Phase A's one WABA got this manually via
     * Business Manager; Phase C connections need it done here. Best-effort:
     * {@code false} means the connection can still be created but won't
     * receive events until this is retried.
     */
    boolean subscribeToWaba(String wabaId, String accessToken);
}
