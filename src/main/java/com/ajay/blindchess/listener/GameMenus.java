package com.ajay.blindchess.listener;

import com.ajay.blindchess.game.GameManager;
import com.ajay.blindchess.game.GameSession;
import com.github.bhlangonijr.chesslib.Side;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;

import java.util.Comparator;
import java.util.List;

final class GameMenus {

    private static final int MAX_OPTIONS = 25;
    private static final String PAGE_PREFIX = "page:";

    private GameMenus() {
    }

    static ActionRow page(
            List<GameSession> games, String playerId, String componentId, String placeholder, int requestedPage
    ) {
        List<GameSession> ordered = games.stream()
                .sorted(Comparator.comparingLong(GameSession::getCreatedAtMillis)
                        .thenComparing(GameSession::getGameId))
                .toList();
        int pageSize = ordered.size() > MAX_OPTIONS ? MAX_OPTIONS - 2 : MAX_OPTIONS;
        int lastPage = (ordered.size() - 1) / pageSize;
        int page = Math.clamp(requestedPage, 0, lastPage);
        StringSelectMenu.Builder menu = StringSelectMenu.create(componentId)
                .setPlaceholder(placeholder);

        if (page > 0) {
            menu.addOption("Previous page", PAGE_PREFIX + (page - 1));
        }

        int first = page * pageSize;
        for (GameSession game : ordered.subList(first, Math.min(first + pageSize, ordered.size()))) {
            boolean white = game.isWhite(playerId);
            String opponent = white ? game.getBlackPlayerId() : game.getWhitePlayerId();
            String description = (white ? "White" : "Black") + " • Opponent: " + opponent;
            if (componentId.startsWith("game-move:")) {
                boolean playerTurn = game.getSideToMove() == (white ? Side.WHITE : Side.BLACK);
                description += playerTurn ? " • Your turn" : " • Opponent's turn";
            }
            menu.addOption("Game " + game.getShortGameId(), game.getGameId(), description);
        }

        if (page < lastPage) {
            menu.addOption("Next page", PAGE_PREFIX + (page + 1));
        }
        return ActionRow.of(menu.build());
    }

    static boolean navigate(StringSelectInteractionEvent event, String playerId, String value) {
        if (!value.startsWith(PAGE_PREFIX)) {
            return false;
        }

        List<GameSession> games = GameManager.getInstance()
                .getActiveGamesForPlayerInChannel(playerId, event.getChannel().getId());
        if (games.isEmpty()) {
            event.editMessage("You have no active games in this channel.")
                    .setComponents()
                    .queue();
            return true;
        }

        int page = Integer.parseInt(value.substring(PAGE_PREFIX.length()));
        event.editComponents(page(
                games, playerId, event.getComponentId(), event.getComponent().getPlaceholder(), page
        )).queue();
        return true;
    }
}
