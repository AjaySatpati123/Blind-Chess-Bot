package com.ajay.blindchess.listener;

import com.ajay.blindchess.game.GameSession;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class GameMenusTest {

    @Test
    void shouldMakeEveryGameSelectableAcrossPagesWithinTheDiscordLimit() {
        List<GameSession> games = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            games.add(new GameSession("channel", "player", "opponent"));
        }

        var selectableIds = new HashSet<String>();
        for (int page = 0; page < 3; page++) {
            var row = GameMenus.page(games, "player", "showboard:player", "Choose a game", page);
            var menu = (StringSelectMenu) row.getComponents().getFirst();
            assertTrue(menu.getOptions().size() <= 25);
            assertEquals(page > 0, hasValue(menu, "page:" + (page - 1)));
            assertEquals(page < 2, hasValue(menu, "page:" + (page + 1)));
            menu.getOptions().stream()
                    .filter(option -> !option.getValue().startsWith("page:"))
                    .forEach(option -> assertTrue(selectableIds.add(option.getValue())));
        }

        assertEquals(games.size(), selectableIds.size());
        assertTrue(games.stream().allMatch(game -> selectableIds.contains(game.getGameId())));
    }

    @Test
    void shouldUseOneMenuWhenExactlyTwentyFiveGamesFit() {
        var games = IntStream.range(0, 25)
                .mapToObj(i -> new GameSession("channel", "player", "opponent"))
                .toList();
        var row = GameMenus.page(games, "player", "showboard:player", "Choose a game", 0);
        var menu = (StringSelectMenu) row.getComponents().getFirst();
        assertEquals(25, menu.getOptions().size());
        assertFalse(hasValue(menu, "page:1"));
    }

    private boolean hasValue(StringSelectMenu menu, String value) {
        return menu.getOptions().stream().anyMatch(option -> option.getValue().equals(value));
    }
}
