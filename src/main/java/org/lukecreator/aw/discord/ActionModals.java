package org.lukecreator.aw.discord;

import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import net.dv8tion.jda.api.modals.Modal;
import org.lukecreator.aw.RobloxAPI;
import org.lukecreator.aw.data.AWTicket;
import org.lukecreator.aw.data.DiscordRobloxLinks;
import org.lukecreator.aw.data.tickets.AWPlayerReportTicket;
import org.lukecreator.aw.data.tickets.AWUnbanTicket;
import org.lukecreator.aw.webserver.PendingRequest;
import org.lukecreator.aw.webserver.PendingRequests;
import org.lukecreator.aw.webserver.requests.BanRequest;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;

/**
 * Contains methods for generating modals associated with tickets that perform pre-set actions when submitted.
 */
public class ActionModals {
    private static final String ACTION_ID_PREFIX = "TICKET-ACTION_";

    /**
     * Action to close the ticket with a custom reason provided by the user
     */
    private static final String ACTION_CLOSE_WITH_REASON = "CWR";
    /**
     * Action to close the ticket with a templated reason that uses user inputs
     */
    private static final String ACTION_CLOSE_WITH_TEMPLATED_REASON = "CWTR";
    /**
     * Action to close the ticket and ban a user with a preset reason
     */
    private static final String ACTION_CLOSE_AND_BAN = "CB";
    /**
     * Action to close the ticket and ban a user with a custom reason provided by the user
     */
    private static final String ACTION_CLOSE_AND_BAN_WITH_REASON = "CBR";
    /**
     * Action to close the ticket and temporarily ban a user with a preset reason
     */
    private static final String ACTION_CLOSE_AND_TEMPBAN = "CTB";
    /**
     * Action to close the ticket and temporarily ban a user with a custom reason provided by the user
     */
    private static final String ACTION_CLOSE_AND_TEMPBAN_WITH_REASON = "CTBR";
    /**
     * Action to close the ticket and change the user's ban length.
     */
    private static final String ACTION_CLOSE_AND_RETIME_BAN = "CRT";
    /**
     * Action to close the ticket and unban a user with a custom reason provided by the user
     */
    private static final String ACTION_CLOSE_AND_UNBAN_WITH_REASON = "CUBR";
    /**
     * Action to close the ticket and blacklist a user from appeals with a custom reason
     */
    private static final String ACTION_CLOSE_AND_APPEAL_BLACKLIST_WITH_REASON = "CABR";


    private static final HashMap<String, Long> stringCache = new HashMap<>();

    private static long encodeString(String text) {
        if (!stringCache.containsKey(text))
            stringCache.put(text, System.currentTimeMillis());
        return stringCache.get(text);
    }

    private static String decodeString(long id) {
        for (var entry : stringCache.entrySet())
            if (entry.getValue() == id)
                return entry.getKey();
        return null;
    }

    public static String createId(String actionId, long ticketId, String... args) {
        if (args.length > 0)
            return ACTION_ID_PREFIX + actionId + "_" + ticketId + "_" + String.join("_", args);
        return ACTION_ID_PREFIX + actionId + "_" + ticketId;
    }

    /**
     * Builds the quick-pick exploit name dropdown shown alongside the free-text exploit field in ban/tempban modals.
     */
    private static Label quickExploitSelectLabel() {
        StringSelectMenu.Builder menu = StringSelectMenu.create("exploit-quick")
                .setPlaceholder("Pick a common reason (optional)")
                .setRequired(false)
                .setRequiredRange(0, 1);
        for (String reason : BanAppealMessages.QUICK_REASONS)
            menu = menu.addOption(reason, reason);
        return Label.of("Quick Reason", menu.build());
    }

    /**
     * Builds the quick-pick bug-abuse reason dropdown shown alongside the free-text exploit field in tempban modals.
     */
    private static Label quickTempbanReasonSelectLabel() {
        StringSelectMenu.Builder menu = StringSelectMenu.create("exploit-quick")
                .setPlaceholder("Pick a common reason (optional)")
                .setRequired(false)
                .setRequiredRange(0, 1);
        for (String reason : BanAppealMessages.QUICK_TEMPBAN_REASONS.keySet())
            menu = menu.addOption(reason, reason);
        return Label.of("Quick Reason", menu.build());
    }

    /**
     * Builds the free-text fallback exploit name field, used when the quick reason dropdown doesn't have what's needed.
     */
    private static Label customExploitInputLabel() {
        return Label.of("Exploit Name (if not listed above)", TextInput.create("exploit", TextInputStyle.SHORT)
                .setPlaceholder("killaura, fly, speed, teleport, etc...")
                .setRequired(false)
                .build());
    }

    /**
     * Reads the moderator's chosen exploit name from a modal built with {@link #quickExploitSelectLabel()} and
     * {@link #customExploitInputLabel()}, preferring the quick-pick dropdown over the free-text field. Returns
     * {@code null} if neither was filled in.
     */
    private static String resolveExploitName(ModalInteractionEvent event) {
        ModalMapping quickMapping = event.getValue("exploit-quick");
        if (quickMapping != null && !quickMapping.getAsStringList().isEmpty())
            return quickMapping.getAsStringList().get(0);

        ModalMapping textMapping = event.getValue("exploit");
        if (textMapping != null && !textMapping.getAsString().isBlank())
            return textMapping.getAsString();

        return null;
    }

    /**
     * Returns whether the moderator picked a reason from the quick-pick dropdown, as opposed to typing a free-text
     * reason, in a modal built with {@link #quickExploitSelectLabel()}/{@link #quickTempbanReasonSelectLabel()}.
     */
    private static boolean isQuickReasonChosen(ModalInteractionEvent event) {
        ModalMapping quickMapping = event.getValue("exploit-quick");
        return quickMapping != null && !quickMapping.getAsStringList().isEmpty();
    }

    public static void sendToImplementation(String actionId, String[] args, ModalInteractionEvent event, AWTicket ticket) throws SQLException {
        switch (actionId) {
            case ACTION_CLOSE_WITH_REASON:
                impl_closeTicketWithCustomReason(event, ticket);
                break;
            case ACTION_CLOSE_WITH_TEMPLATED_REASON:
                impl_closeTicketWithTemplatedReason(event, ticket, Long.parseLong(args[0]));
                break;
            case ACTION_CLOSE_AND_BAN:
                impl_closeTicketAndBanWithPresetReason(event, ticket, Long.parseLong(args[0]));
                break;
            case ACTION_CLOSE_AND_BAN_WITH_REASON:
                impl_closeTicketAndBanWithCustomReason(event, ticket);
                break;
            case ACTION_CLOSE_AND_TEMPBAN:
                impl_closeTicketAndTempbanWithPresetReason(event, ticket, Long.parseLong(args[0]));
                break;
            case ACTION_CLOSE_AND_TEMPBAN_WITH_REASON:
                impl_closeTicketAndTempbanWithCustomReason(event, ticket);
                break;
            case ACTION_CLOSE_AND_RETIME_BAN:
                impl_closeTicketAndRetimeBan(event, ticket);
            case ACTION_CLOSE_AND_UNBAN_WITH_REASON:
                impl_closeTicketAndUnbanWithCustomReason(event, ticket);
                break;
            case ACTION_CLOSE_AND_APPEAL_BLACKLIST_WITH_REASON:
                impl_closeTicketAndBlacklistWithCustomReason(event, ticket);
                break;
        }
    }

    /**
     * Create a modal which allows the opener to close the ticket with a custom reason.
     *
     * @param ticket The ticket to close when this modal is submitted.
     */
    public static Modal closeTicketWithCustomReason(AWTicket ticket) {
        return Modal
                .create(createId(ACTION_CLOSE_WITH_REASON, ticket.id), "Resolve Ticket with Reason")
                .addComponents(Label.of("Reason", TextInput.create("reason", TextInputStyle.PARAGRAPH)
                        .setPlaceholder("e.g., please only open one ticket at a time!")
                        .setRequired(true)
                        .build()
                )).build();
    }

    private static void impl_closeTicketWithCustomReason(ModalInteractionEvent event, AWTicket ticket) throws SQLException {
        ModalMapping reasonMapping = event.getValue("reason");
        if (reasonMapping == null) {
            event.reply("Strange error: missing field in the modal response?").queue();
            return;
        }

        String reason = reasonMapping.getAsString();
        if (reason.isBlank())
            reason = "No reason provided.";

        // cancel the interaction, ticket is about to close
        event.deferEdit().queue();

        // close the ticket
        User closedBy = event.getUser();
        ticket.close(event.getJDA(), closedBy, reason, null, null);

        if (ticket.type().isAppealsServer() && ticket instanceof AWUnbanTicket unbanTicket) {
            // create transcript
            String actionDescription = "Closed without action for reason: `%s`".formatted(reason);
            unbanTicket.sendTranscriptsMessage(event.getJDA(), closedBy, actionDescription);
        }
    }

    /**
     * Creates a modal that allows the opener to close a ticket with a pre-set templated reason.
     * <p>
     * The {@code templateInputs} will be passed into the created modal directly. The ID of each input will be used
     * as a replacement key (surrounded by {curly braces}) inside the template string once the modal is submitted.
     * <p>
     * For example, if an input has the ID {@code name}, you can place its submitted value into the template string like so:
     * <ul>
     *     <li>{@code "Hey, {name}! We couldn't do anything about this ticket!"}</li>
     * </ul>
     *
     * @param ticket         The ticket to close when this modal is submitted.
     * @param modalTitle     The title of the modal displayed to the user. Max length {@value Modal#MAX_TITLE_LENGTH}.
     * @param templateString The string template to be used for generating the reason.
     * @param templateInputs Input fields to populate the template string. At least one and at most five inputs are required.
     * @return A constructed modal with the specified parameters and input fields.
     */
    public static Modal closeTicketWithTemplatedReason(AWTicket ticket, String modalTitle, String templateString, Label... templateInputs) {
        assert templateInputs.length > 0 && templateInputs.length <= 5;

        long templateStringEncoded = encodeString(templateString);
        Modal.Builder modal = Modal.create(createId(ACTION_CLOSE_WITH_TEMPLATED_REASON, ticket.id, String.valueOf(templateStringEncoded)), modalTitle);
        modal.addComponents(templateInputs);
        return modal.build();
    }

    public static void impl_closeTicketWithTemplatedReason(ModalInteractionEvent event, AWTicket ticket, long templateStringEncoded) throws SQLException {
        String templateString = decodeString(templateStringEncoded);
        if (templateString == null) {
            event.reply("Strange error: lost the template string?").queue();
            return;
        }

        List<ModalMapping> inputs = event.getValues();

        for (ModalMapping input : inputs) {
            String replacementKey = "{" + input.getCustomId() + '}';
            String value = input.getAsString();
            templateString = templateString.replace(replacementKey, value);
        }

        // cancel the interaction, ticket is about to close
        event.deferEdit().queue();

        // close the ticket
        User closedBy = event.getUser();
        ticket.close(event.getJDA(), closedBy, templateString, null, null);

        if (ticket.type().isAppealsServer() && ticket instanceof AWUnbanTicket unbanTicket) {
            // create transcript
            String actionDescription = "Closed without action for reason: `%s`".formatted(templateString);
            unbanTicket.sendTranscriptsMessage(event.getJDA(), closedBy, actionDescription);
        }
    }

    public static Modal closeTicketAndBanWithPresetReason(AWPlayerReportTicket ticket, String presetReason) {
        long reasonEncoded = encodeString(presetReason);
        return Modal
                .create(createId(ACTION_CLOSE_AND_BAN, ticket.id, String.valueOf(reasonEncoded)), "Close Ticket and Ban")
                .addComponents(quickExploitSelectLabel())
                .addComponents(customExploitInputLabel())
                .build();
    }

    private static void impl_closeTicketAndBanWithPresetReason(ModalInteractionEvent event, AWTicket _ticket, long presetReasonEncoded) throws SQLException {
        final AWPlayerReportTicket ticket = (AWPlayerReportTicket) _ticket;
        final String exploit = resolveExploitName(event);
        if (exploit == null) {
            event.reply("Pick a quick reason or type an exploit name.").setEphemeral(true).queue();
            return;
        }
        String presetReason = decodeString(presetReasonEncoded);
        if (presetReason == null) {
            event.reply("Strange error: lost the pre-set reason?").queue();
            return;
        }
        // full appeal message (reason + 6-month appeal date), shown wherever the ban's reason is surfaced
        final String banReason = BanAppealMessages.generate(exploit);
        User closedBy = event.getUser();
        Long _closedByRobloxId = DiscordRobloxLinks.robloxIdFromDiscordId(closedBy.getIdLong());

        if (_closedByRobloxId == null) {
            event.reply("Moderator: failed to get your linked Roblox ID.").queue();
            return;
        }

        final long toBanId = ticket.getAccusedUser().userId();
        final long closedByRobloxId = _closedByRobloxId;

        // cancel the interaction
        event.deferEdit().queue();

        // ban the user in-game after the next poll
        BanRequest banRequest = new BanRequest(
                PendingRequest.getNextRequestId(),
                toBanId,
                closedByRobloxId,
                banReason,
                true,
                0L,
                ticket.getEvidenceId(),
                ticket.id
        );

        PendingRequests.add(banRequest);

        // close the ticket
        ticket.close(event.getJDA(), closedBy, presetReason, null, ticket.returnEmbedIfExternalEvidence());
        ticket.closeRelated(event.getJDA(), closedBy, presetReason, null);

        // file a physical report in the #in-game-punishments
        if (ticket.hasEvidence()) {
            String[] allEvidenceURLs = ticket.retrieveEvidenceURLs();
            String physicalReport = AWPlayerReportTicket.buildInGamePunishmentsRecord(event.getUser(), ticket.getAccusedUser(), ticket.getRuleBroken(), exploit, ticket.id, allEvidenceURLs);
            AWPlayerReportTicket.sendInGamePunishmentsMessage(event.getJDA(), physicalReport).queue();
        }
    }

    public static Modal closeTicketAndBanWithCustomReason(AWPlayerReportTicket ticket) {
        return Modal
                .create(createId(ACTION_CLOSE_AND_BAN_WITH_REASON, ticket.id), "Close Ticket and Ban")
                .addComponents(quickExploitSelectLabel())
                .addComponents(customExploitInputLabel())
                .addComponents(Label.of("Ticket Close Reason", TextInput.create("reason", TextInputStyle.SHORT)
                        .setPlaceholder("e.g.: Banned, but please try to record in a higher resolution next time!")
                        .setRequired(true)
                        .build()))
                .build();
    }

    private static void impl_closeTicketAndBanWithCustomReason(ModalInteractionEvent event, AWTicket _ticket) throws SQLException {
        final AWPlayerReportTicket ticket = (AWPlayerReportTicket) _ticket;
        final String exploit = resolveExploitName(event);
        ModalMapping reasonMapping = event.getValue("reason");
        if (exploit == null || reasonMapping == null) {
            event.reply("Pick a quick reason or type an exploit name.").setEphemeral(true).queue();
            return;
        }

        final String reason = reasonMapping.getAsString();
        // full appeal message (reason + 6-month appeal date), shown wherever the ban's reason is surfaced
        final String banReason = BanAppealMessages.generate(exploit);

        User closedBy = event.getUser();
        Long _closedByRobloxId = DiscordRobloxLinks.robloxIdFromDiscordId(closedBy.getIdLong());

        if (_closedByRobloxId == null) {
            event.reply("Moderator: failed to get your linked Roblox ID.").queue();
            return;
        }

        final long toBanId = ticket.getAccusedUser().userId();
        final long closedByRobloxId = _closedByRobloxId;

        // cancel the interaction
        event.deferEdit().queue();

        // ban the user in-game after the next poll
        BanRequest banRequest = new BanRequest(
                PendingRequest.getNextRequestId(),
                toBanId,
                closedByRobloxId,
                banReason,
                true,
                0L,
                ticket.getEvidenceId(),
                ticket.id
        );
        PendingRequests.add(banRequest);

        // close the ticket
        ticket.close(event.getJDA(), closedBy, reason, null, ticket.returnEmbedIfExternalEvidence());
        ticket.closeRelated(event.getJDA(), closedBy, reason, null);

        // file a physical report in the #in-game-punishments
        if (ticket.hasEvidence()) {
            StringBuilder physicalReport = new StringBuilder();
            RobloxAPI.User accused = ticket.getAccusedUser();
            physicalReport.append(accused.username());
            physicalReport.append(" - (").append(accused.userId()).append(") - ");
            physicalReport.append("[Roblox Profile](").append(accused.getProfileURL()).append(") - Banned by ").append(event.getUser().getAsMention()).append('\n');
            physicalReport.append(ticket.getRuleBroken()).append(" - ").append(exploit).append('\n');
            physicalReport.append("-# Ticket #").append(ticket.id).append('\n');
            physicalReport.append(ticket.getEvidenceURL());
            AWPlayerReportTicket.sendInGamePunishmentsMessage(event.getJDA(), physicalReport.toString()).queue();
        }
    }

    public static Modal closeTicketAndTempbanWithPresetReason(AWPlayerReportTicket ticket, String presetReason) {
        long reasonEncoded = encodeString(presetReason);
        return Modal
                .create(createId(ACTION_CLOSE_AND_TEMPBAN, ticket.id, String.valueOf(reasonEncoded)), "Close Ticket and Temporarily Ban")
                .addComponents(quickTempbanReasonSelectLabel())
                .addComponents(customExploitInputLabel())
                .addComponents(Label.of("Duration (days)", TextInput.create("duration", TextInputStyle.SHORT)
                        .setRequired(true)
                        .build()))
                .build();
    }

    private static void impl_closeTicketAndTempbanWithPresetReason(ModalInteractionEvent event, AWTicket _ticket, long presetReasonEncoded) throws SQLException {
        final AWPlayerReportTicket ticket = (AWPlayerReportTicket) _ticket;
        final String exploit = resolveExploitName(event);
        ModalMapping durationMapping = event.getValue("duration");
        if (exploit == null) {
            event.reply("Pick a quick reason or type an exploit name.").setEphemeral(true).queue();
            return;
        }
        if (durationMapping == null) {
            event.reply("Strange error: missing field in the modal response?").queue();
            return;
        }
        final String duration = durationMapping.getAsString();
        // quick-picked bug-abuse reasons get the "reset and don't abuse" message; free-typed reasons stay as-is
        final String banReason = isQuickReasonChosen(event) ? BanAppealMessages.QUICK_TEMPBAN_REASONS.get(exploit) : exploit;

        try {
            long daysDuration = Long.parseLong(duration);
            String presetReason = decodeString(presetReasonEncoded);
            if (presetReason == null) {
                event.reply("Strange error: lost the pre-set reason?").queue();
                return;
            }
            User closedBy = event.getUser();
            Long _closedByRobloxId = DiscordRobloxLinks.robloxIdFromDiscordId(closedBy.getIdLong());

            if (_closedByRobloxId == null) {
                event.reply("Moderator: failed to get your linked Roblox ID.").queue();
                return;
            }

            final long toBanId = ticket.getAccusedUser().userId();
            final long closedByRobloxId = _closedByRobloxId;

            // cancel the interaction
            event.deferEdit().queue();

            // ban the user in-game after the next poll
            BanRequest banRequest = new BanRequest(
                    PendingRequest.getNextRequestId(),
                    toBanId,
                    closedByRobloxId,
                    banReason,
                    false,
                    daysDuration * 86400000L,
                    ticket.getEvidenceId(),
                    ticket.id
            );
            PendingRequests.add(banRequest);

            // close the ticket
            ticket.close(event.getJDA(), closedBy, presetReason, null, ticket.returnEmbedIfExternalEvidence());
            ticket.closeRelated(event.getJDA(), closedBy, presetReason, null);

            // file a physical report in the #in-game-punishments
            if (ticket.hasEvidence()) {
                StringBuilder physicalReport = new StringBuilder();
                RobloxAPI.User accused = ticket.getAccusedUser();
                physicalReport.append(accused.username());
                physicalReport.append(" - (").append(accused.userId()).append(") - ");
                physicalReport.append("[Roblox Profile](").append(accused.getProfileURL()).append(") - Temp-Banned by ").append(event.getUser().getAsMention()).append('\n');
                physicalReport.append(ticket.getRuleBroken()).append(" - ").append(exploit).append('\n');
                physicalReport.append("-# Ticket #").append(ticket.id).append('\n');
                physicalReport.append("-# Temporary ban, duration: ").append(daysDuration).append(" days").append('\n');
                physicalReport.append(ticket.getEvidenceURL());
                AWPlayerReportTicket.sendInGamePunishmentsMessage(event.getJDA(), physicalReport.toString()).queue();
            }
        } catch (NumberFormatException ignored) {
            event.reply("Duration in days must be a valid number. (got \"%s\")".formatted(duration)).queue();
            return;
        }
    }

    public static Modal closeTicketAndTempbanWithCustomReason(AWPlayerReportTicket ticket) {
        return Modal
                .create(createId(ACTION_CLOSE_AND_TEMPBAN_WITH_REASON, ticket.id), "Close Ticket and Ban")
                .addComponents(quickTempbanReasonSelectLabel())
                .addComponents(customExploitInputLabel())
                .addComponents(Label.of("Ticket Close Reason", TextInput.create("reason", TextInputStyle.SHORT)
                        .setPlaceholder("e.g.: Banned, but please try to record in a higher resolution next time!")
                        .setRequired(true)
                        .build()))
                .addComponents(Label.of("Duration (days)", TextInput.create("duration", TextInputStyle.SHORT)
                        .setRequired(true)
                        .build()))
                .build();
    }

    private static void impl_closeTicketAndTempbanWithCustomReason(ModalInteractionEvent event, AWTicket _ticket) throws SQLException {
        final AWPlayerReportTicket ticket = (AWPlayerReportTicket) _ticket;
        final String exploit = resolveExploitName(event);
        ModalMapping reasonMapping = event.getValue("reason");
        ModalMapping durationMapping = event.getValue("duration");
        if (exploit == null) {
            event.reply("Pick a quick reason or type an exploit name.").setEphemeral(true).queue();
            return;
        }
        if (reasonMapping == null || durationMapping == null) {
            event.reply("Strange error: missing field in the modal response?").queue();
            return;
        }
        final String reason = reasonMapping.getAsString();
        final String duration = durationMapping.getAsString();
        // quick-picked bug-abuse reasons get the "reset and don't abuse" message; free-typed reasons stay as-is
        final String banReason = isQuickReasonChosen(event) ? BanAppealMessages.QUICK_TEMPBAN_REASONS.get(exploit) : exploit;

        try {
            long daysDuration = Long.parseLong(duration);
            User closedBy = event.getUser();
            Long _closedByRobloxId = DiscordRobloxLinks.robloxIdFromDiscordId(closedBy.getIdLong());

            if (_closedByRobloxId == null) {
                event.reply("Moderator: failed to get your linked Roblox ID.").queue();
                return;
            }

            final long toBanId = ticket.getAccusedUser().userId();
            final long closedByRobloxId = _closedByRobloxId;

            // cancel the interaction
            event.deferEdit().queue();

            // ban the user in-game after the next poll
            BanRequest banRequest = new BanRequest(
                    PendingRequest.getNextRequestId(),
                    toBanId,
                    closedByRobloxId,
                    banReason,
                    false,
                    daysDuration * 86400000L,
                    ticket.getEvidenceId(),
                    ticket.id
            );
            PendingRequests.add(banRequest);

            // close the ticket
            ticket.close(event.getJDA(), closedBy, reason, null, ticket.returnEmbedIfExternalEvidence());
            ticket.closeRelated(event.getJDA(), closedBy, reason, null);

            // file a physical report in the #in-game-punishments
            if (ticket.hasEvidence()) {
                StringBuilder physicalReport = new StringBuilder();
                RobloxAPI.User accused = ticket.getAccusedUser();
                physicalReport.append(accused.username());
                physicalReport.append(" - (").append(accused.userId()).append(") - ");
                physicalReport.append("[Roblox Profile](").append(accused.getProfileURL()).append(") - Temp-Banned by ").append(event.getUser().getAsMention()).append('\n');
                physicalReport.append(ticket.getRuleBroken()).append(" - ").append(exploit).append('\n');
                physicalReport.append("-# Ticket #").append(ticket.id).append('\n');
                physicalReport.append("-# Temporary ban, duration: ").append(daysDuration).append(" days").append('\n');
                physicalReport.append(ticket.getEvidenceURL());
                AWPlayerReportTicket.sendInGamePunishmentsMessage(event.getJDA(), physicalReport.toString()).queue();
            }
        } catch (NumberFormatException ignored) {
            event.reply("Duration in days must be a valid number. (got \"%s\")".formatted(duration)).queue();
            return;
        }
    }

    public static Modal closeTicketAndRetimeBan(AWUnbanTicket ticket) {
        return Modal
                .create(createId(ACTION_CLOSE_AND_RETIME_BAN, ticket.id), "Close Ticket and Retime Ban")
                .addComponents(Label.of("New Duration (days)", TextInput.create("duration", TextInputStyle.SHORT)
                        .setPlaceholder("Type -1 to make the ban permanent.")
                        .setRequired(true)
                        .build()))
                .build();
    }

    private static void impl_closeTicketAndRetimeBan(ModalInteractionEvent event, AWTicket _ticket) throws SQLException {
        final AWUnbanTicket ticket = (AWUnbanTicket) _ticket;

        if (ticket.isForDiscord()) {
            event.reply("This action only works on tickets for Roblox bans.").setEphemeral(true).queue();
            return;
        }

        ModalMapping durationMapping = event.getValue("duration");
        if (durationMapping == null) {
            event.reply("Strange error: missing field in the modal response?").setEphemeral(true).queue();
            return;
        }
        final String duration = durationMapping.getAsString();

        try {
            long durationLong = Long.parseLong(duration);

            if (durationLong < -1) {
                event.reply("Duration must be a valid positive number, or -1 for a permanent ban. (got `%d`)".formatted(durationLong)).setEphemeral(true).queue();
                return;
            }

            long durationMs = durationLong * (24 * 60 * 60 * 1000);
            boolean isPermanent = durationLong == -1;
            long userIdToBan = ticket.getIdToUnban();
            User closedBy = event.getUser();
            Long moderatorId = DiscordRobloxLinks.robloxIdFromDiscordId(closedBy.getIdLong());

            if (moderatorId == null) {
                event.reply("Moderator: failed to get your linked Roblox ID.").setEphemeral(true).queue();
                return;
            }

            String reason = isPermanent ?
                    "Ban length corrected, thanks for letting us know :)" :
                    "Ban length corrected to %d days, thanks for letting us know :)".formatted(durationLong);

            // stop the interaction here
            event.deferEdit().queue();

            // send a new ban request to correct the duration
            PendingRequest request = new BanRequest(PendingRequest.getNextRequestId(), userIdToBan, moderatorId,
                    "Ban length correction", isPermanent, isPermanent ? 0L : durationMs, null, ticket.id);
            PendingRequests.add(request);

            // close the ticket with no further action
            ticket.close(event.getJDA(), closedBy, reason, null, null);

            // create transcript
            String actionDescription = "Ban duration changed to %d day(s)".formatted(durationLong);
            ticket.sendTranscriptsMessage(event.getJDA(), closedBy, actionDescription);
        } catch (NumberFormatException ignored) {
            event.reply("Duration must be a valid positive number, or -1 for a permanent ban. (got \"%s\")".formatted(duration)).setEphemeral(true).queue();
            return;
        }
    }

    public static Modal closeTicketAndUnbanWithCustomReason(AWUnbanTicket ticket) {
        return Modal
                .create(createId(ACTION_CLOSE_AND_UNBAN_WITH_REASON, ticket.id), "Close Ticket and Unban")
                .addComponents(Label.of("Ticket Close Reason", TextInput.create("reason", TextInputStyle.PARAGRAPH)
                        .setPlaceholder("e.g.: Unbanned, but seriously, re-read the rules.")
                        .setRequired(true)
                        .build()))
                .build();
    }

    public static void impl_closeTicketAndUnbanWithCustomReason(ModalInteractionEvent event, AWTicket _ticket) throws SQLException {
        final AWUnbanTicket ticket = (AWUnbanTicket) _ticket;
        ModalMapping reasonMapping = event.getValue("reason");
        if (reasonMapping == null) {
            event.reply("Strange error: missing field in the modal response?").setEphemeral(true).queue();
            return;
        }
        final String reason = reasonMapping.getAsString();

        User closedBy = event.getUser();

        // cancel the interaction
        event.deferEdit().queue();

        // ban the user in-game after the next poll
        ticket.closeAndUnban(event.getJDA(), closedBy, reason, null);

        // file a physical report in the #transcripts channel
        String actionDescription = "Unbanned for `%s`".formatted(reason.replace("`", ""));
        ticket.sendTranscriptsMessage(event.getJDA(), closedBy, actionDescription);
    }

    public static Modal closeTicketAndBlacklistWithCustomReason(AWUnbanTicket ticket) {
        return Modal
                .create(createId(ACTION_CLOSE_AND_APPEAL_BLACKLIST_WITH_REASON, ticket.id), "Close Ticket and Blacklist")
                .addComponents(Label.of("Blacklist Reason", TextInput.create("blacklist-reason", TextInputStyle.PARAGRAPH)
                        .setPlaceholder("This will not show to the user.")
                        .setRequired(true)
                        .build()))
                .addComponents(Label.of("Ticket Close Reason", TextInput.create("close-reason", TextInputStyle.PARAGRAPH)
                        .setPlaceholder("The reason to show to the user.")
                        .setRequired(true)
                        .build()))
                .build();
    }

    public static void impl_closeTicketAndBlacklistWithCustomReason(ModalInteractionEvent event, AWTicket _ticket) throws SQLException {
        final AWUnbanTicket ticket = (AWUnbanTicket) _ticket;
        ModalMapping blacklistReasonMapping = event.getValue("blacklist-reason");
        ModalMapping closeReasonMapping = event.getValue("close-reason");
        if (blacklistReasonMapping == null || closeReasonMapping == null) {
            event.reply("Strange error: missing field in the modal response?").setEphemeral(true).queue();
            return;
        }
        final String blacklistReason = blacklistReasonMapping.getAsString();
        String _closeReason = closeReasonMapping.getAsString();

        if (blacklistReason.isBlank()) {
            event.reply("Blacklist reason cannot be blank.").queue();
            return;
        }

        String closeReason = _closeReason.isBlank() ? "Blacklisted" : _closeReason;
        User closedBy = event.getUser();
        Long _closedByRobloxId = DiscordRobloxLinks.robloxIdFromDiscordId(closedBy.getIdLong());

        if (_closedByRobloxId == null) {
            event.reply("Moderator: failed to get your linked Roblox ID.").queue();
            return;
        }

        // cancel the interaction
        event.deferEdit().queue();

        // blacklist the user
        ticket.closeAndBlacklist(event.getJDA(), closedBy, closeReason, blacklistReason + " Ticket ID: " + ticket.id, null);

        // file a physical report in the #transcripts channel
        String actionDescription = "Blacklisted for `%s` (ticket %d)".formatted(blacklistReason.replace("`", ""), ticket.id);
        ticket.sendTranscriptsMessage(event.getJDA(), closedBy, actionDescription);
    }
}
