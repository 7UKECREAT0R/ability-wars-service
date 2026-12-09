package org.lukecreator.aw.data;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageHistory;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import org.apache.commons.collections4.queue.CircularFifoQueue;
import org.jetbrains.annotations.Nullable;
import org.lukecreator.aw.AWDatabase;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Holds a cache of open tickets and provides a method for loading open tickets from the database.
 */
public class AWTicketsManager {
    public static final HashMap<String, AWTicket> AWAITING_MODAL_RESPONSE = new HashMap<>();
    private static final HashMap<Long, AWTicket> OPEN_TICKETS_BY_ID = new HashMap<>();
    private static final HashMap<Long, AWTicket> OPEN_TICKETS_BY_DISCORD_CHANNEL_ID = new HashMap<>();
    private static final CircularFifoQueue<AWTicket> RECENTLY_CLOSED_TICKETS = new CircularFifoQueue<>(25);

    /**
     * Adds a recently closed ticket to the internal cache.
     * If the cache reaches its maximum capacity,
     * the oldest ticket will automatically be removed to make space for the new one.
     *
     * @param ticket The ticket to be added to the recently closed tickets cache.
     */
    public static void addRecentlyClosedTicket(AWTicket ticket) {
        RECENTLY_CLOSED_TICKETS.add(ticket);
    }

    /**
     * Retrieves an array of recently closed tickets, up to a specified maximum count.
     * If the specified count exceeds the number of available recently closed tickets,
     * only the available tickets will be returned.
     *
     * @param count The maximum number of recently closed tickets to retrieve.
     * @return An array of recently closed tickets, up to the specified count, but not always.
     * Check the length of the returned array before using it!
     */
    public static AWTicket[] getRecentlyClosedTickets(int count) {
        int historySize = RECENTLY_CLOSED_TICKETS.size();
        if (historySize < count)
            count = historySize;

        AWTicket[] result = new AWTicket[count];
        for (int i = 0; i < count; i++)
            result[i] = RECENTLY_CLOSED_TICKETS.get((historySize - 1) - i);
        return result;
    }

    /**
     * Retrieves a collection of all open tickets currently stored in the cache.
     *
     * @return A collection of open tickets, sourced from the cache.
     */
    public static Collection<AWTicket> getOpenTickets() {
        return OPEN_TICKETS_BY_ID.values();
    }

    /**
     * Loads all open tickets from the database into the cache. Discards the previous contents of the cache, if any.
     * This can use the database for quite a while, since it needs {@code N+1} individual accesses to load all the tickets.
     *
     * @throws SQLException If something went wrong with the database for some reason.
     */
    public static void loadTicketsFromDatabase() throws SQLException {
        OPEN_TICKETS_BY_ID.clear();
        OPEN_TICKETS_BY_DISCORD_CHANNEL_ID.clear();

        // collect a list of open ticket IDs
        try (var statement = AWDatabase.connection.prepareStatement("""
                SELECT ticket_id from tickets where is_open = TRUE""")) {
            try (var results = statement.executeQuery()) {
                while (results.next()) {
                    var ticketId = results.getLong(1);
                    AWTicket ticket = AWTicket.loadFromDatabase(ticketId);
                    if (ticket == null)
                        continue;
                    OPEN_TICKETS_BY_ID.put(ticketId, ticket);
                    OPEN_TICKETS_BY_DISCORD_CHANNEL_ID.put(ticket.getDiscordChannelId(), ticket);
                }
            }
        }

        // any additional necessary setup for specific ticket types
        CompletableFuture.runAsync(() -> {
            final Collection<AWTicket> _openTickets = getOpenTickets();
            final AWTicket[] openTickets = _openTickets.toArray(AWTicket[]::new);

            for (int i = 0; i < openTickets.length; i++) {
                AWTicket ticket = openTickets[i];
                ticket.afterCacheLoaded();
                System.out.println("Ticket " + i + "/" + openTickets.length + " loaded\t\t(" + ticket.getDiscordChannelId() + ")");
            }
            System.out.println("Tickets have all finished loading.");
        });
    }

    /**
     * Runs a fairly intensive task which cleans up any "dead tickets".
     * These almost always exist due to a bug and take up space preventing users from fully filling up the category.
     * <p>
     * For a ticket to be dead, it must satisfy one of the following conditions:
     * <ul>
     *     <li>Its {@link AWTicket#getDiscordChannelId()} doesn't resolve to a valid channel.</li>
     *     <li>
     *      A ticket channel's dashboard message is missing (likely deleted by accident).
     *      The dashboard message must be sent by the owned bot, have an embed in it, and have an action row with components in it.
     *     </li>
     *     <li>A channel in a ticket category doesn't have an open ticket linked to it.</li>
     * </ul>
     * <p>
     * This should be run maybe once on bot start and be available via a command in case something breaks. This function
     * is also fully synchronous and uses quite a few requests (a lot), so run it sparingly!
     *
     * @param jda                   The API instance to initiate the deletions from.
     * @param afterCollectedTickets If not null, this will be called before the cleanup begins. The number of tickets that will be cleaned up is passed as the argument.
     * @param afterDone             If not null, this will be called after the cleanup is completed. A non-null list of strings describes any errors that occurred during the process.
     */
    public static void deadTicketCleanup(JDA jda, @Nullable Consumer<Integer> afterCollectedTickets, @Nullable Consumer<List<String>> afterDone) {
        List<String> errors = new ArrayList<>();
        List<AWTicket> deadTickets = new ArrayList<>();

        final long selfUserId = jda.getSelfUser().getIdLong();

        for (AWTicket ticket : OPEN_TICKETS_BY_ID.values()) {
            long channelId = ticket.getDiscordChannelId();
            long guildId = ticket.type().guildId;

            // collect tickets which don't have a valid channel
            if (channelId == 0L || channelId == -1L) {
                deadTickets.add(ticket);
                continue;
            }
            Guild ticketGuild = jda.getGuildById(guildId);
            if (ticketGuild == null) {
                errors.add("Failed to get the guild %d which was requested by ticket type %s.".formatted(guildId, ticket.type().identifier));
                continue;
            }
            TextChannel channel = ticketGuild.getTextChannelById(channelId);
            if (channel == null) {
                deadTickets.add(ticket);
                continue;
            }

            // collect tickets where the dashboard message is missing
            MessageHistory history = channel.getHistoryFromBeginning(3).complete();
            List<Message> messages = history.getRetrievedHistory();
            boolean foundDashboardMessage = false;
            for (Message message : messages) {
                if (message.getAuthor().getIdLong() != selfUserId)
                    continue;
                if (!message.getComponents().isEmpty() && !message.getEmbeds().isEmpty()) {
                    foundDashboardMessage = true;
                    break;
                }
            }
            if (!foundDashboardMessage)
                deadTickets.add(ticket);
        }

        if (afterCollectedTickets != null)
            afterCollectedTickets.accept(deadTickets.size());

        // remove them silently
        for (AWTicket deadTicket : deadTickets) {
            try {
                deadTicket.cleanup(jda);
            } catch (SQLException e) {
                errors.add("Failed to cleanup dead ticket %d due to database error: %s".formatted(deadTicket.id, e.getMessage()));
            }
        }

        // find and remove channels which are not linked to any ticket
        for (AWTicket.Type type : AWTicket.Type.values()) {
            Guild guild = jda.getGuildById(type.guildId);
            if (guild == null) {
                errors.add("Failed to get the guild %d which was requested by ticket type %s.".formatted(type.guildId, type.identifier));
                continue;
            }
            Category[] categories;
            if (type.hasOverflowCategory())
                categories = new Category[]{guild.getCategoryById(type.channelCategoryId), guild.getCategoryById(type.overflowCategoryId)};
            else
                categories = new Category[]{guild.getCategoryById(type.channelCategoryId)};

            for (Category category : categories) {
                if (category == null) {
                    errors.add("Failed to get the category (overflow or regular) for ticket type %s".formatted(type.name()));
                    continue;
                }
                List<TextChannel> channels = category.getTextChannels();
                for (TextChannel channel : channels) {
                    if (getTicketFromCacheByDiscordChannel(channel) == null)
                        channel.delete().complete(); // delete the channel since there's no ticket linked to it
                }
            }
        }

        if (afterDone != null)
            afterDone.accept(errors);
    }

    /**
     * Adds a new ticket to the manager. This method DOESN'T commit the ticket to the database, only the cache. Use {@link AWTicket#updateInDatabase()} once you're ready.
     *
     * @param ticket The ticket to add.
     */
    public static void addNewTicketToCache(AWTicket ticket) {
        OPEN_TICKETS_BY_ID.put(ticket.id, ticket);
        OPEN_TICKETS_BY_DISCORD_CHANNEL_ID.put(ticket.getDiscordChannelId(), ticket);
    }

    /**
     * Retrieves a ticket from the cache based on the associated Ticket ID.
     *
     * @param ticketID The ticket ID associated with the ticket.
     * @return The ticket associated with the specified Ticket ID, or {@code null} if no ticket is found.
     */
    public static AWTicket getTicketFromCache(long ticketID) {
        return OPEN_TICKETS_BY_ID.get(ticketID);
    }

    /**
     * Retrieves a ticket from the cache based on the provided Discord text channel.
     *
     * @param textChannel The Discord text channel associated with the ticket.
     * @return The ticket associated with the specified text channel, or {@code null} if no ticket is found.
     */
    public static @Nullable AWTicket getTicketFromCacheByDiscordChannel(TextChannel textChannel) {
        return getTicketFromCacheByDiscordChannelId(textChannel.getIdLong());
    }

    /**
     * Retrieves a ticket from the cache based on the associated Discord channel ID.
     *
     * @param discordChannelId The Discord channel ID associated with the ticket.
     * @return The ticket associated with the specified Discord channel ID, or {@code null} if no ticket is found.
     */
    public static AWTicket getTicketFromCacheByDiscordChannelId(long discordChannelId) {
        return OPEN_TICKETS_BY_DISCORD_CHANNEL_ID.get(discordChannelId);
    }

    /**
     * Removes the ticket associated with the given Ticket ID from the cache
     * and adds it to the recently closed tickets cache.
     *
     * @param ticketID The ID of the ticket to be removed from the cache.
     */
    public static void removeTicketFromCache(long ticketID) {
        AWTicket ticket0 = OPEN_TICKETS_BY_ID.remove(ticketID);
        AWTicket ticket1 = OPEN_TICKETS_BY_DISCORD_CHANNEL_ID.remove(ticketID);

        AWTicket ticket = ticket0 == null ? ticket1 : ticket0;

        if (ticket != null)
            addRecentlyClosedTicket(ticket);
    }

}
