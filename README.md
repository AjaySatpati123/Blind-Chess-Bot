# Blind Chess Bot

Play blindfold chess against another person in a Discord server. Send moves as ordinary messages in standard algebraic notation (SAN), and the bot checks whose turn it is and whether the move is legal. The bot shows the starting position, then leaves it to you to keep track of the board.

## Play a game

1. In a server channel, run `/start` and select an opponent.
2. Your opponent accepts the challenge and chooses **White**, **Black**, or **Random**. White moves first.
3. Send one move per message in the same channel, such as `e4`, `Nf3`, `exd5`, `O-O+`, or `e8=Q`. When you have multiple active games in that channel, pick the game from the bot's menu. Use **Next page** or **Previous page** if the list spans several pages.

| Command | What it does |
| --- | --- |
| `/start opponent:@player` | Challenge another player. |
| `/showboard` | Reveal the current board privately for 30 seconds. The channel is told that you used a reveal. |
| `/draw` | Offer a draw. The opponent can accept or decline. |
| `/resign` | Resign after confirming. Your opponent wins. |
| `/cancel` | Ask your opponent to end the game by mutual agreement. |

The bot posts the final board after a game ends through play, an accepted draw, or resignation. If the move and reveal histories exceed Discord's message limit, the bot attaches the full summary as a text file. Moves and commands are available in server channels.

## Run your own bot

### Set up Discord

1. Create an application in the [Discord Developer Portal](https://discord.com/developers/applications) and obtain its bot token.
2. On the **Bot** page, enable **Message Content Intent** under **Privileged Gateway Intents** so the bot can read moves sent as channel messages. See [Discord's gateway documentation](https://docs.discord.com/developers/events/gateway#privileged-intents).
3. Under **Installation**, configure **Guild Install** with the `bot` and `applications.commands` scopes, then use the install link to add the app to your server. Give the bot **View Channel**, **Send Messages**, and **Attach Files** in the channel where you'll play. See [Discord's installation guide](https://docs.discord.com/developers/quick-start/getting-started#setting-up-an-install-link).

### Build and start

Install JDK 21 and Maven. Clone the repository, then build from its root.

```sh
git clone https://github.com/AjaySatpati123/Blind-Chess-Bot.git
cd Blind-Chess-Bot
mvn package dependency:copy-dependencies "-DincludeScope=runtime"
```

Set `DISCORD_BOT_TOKEN` in the shell used to launch the bot. Replace the placeholder with your token and keep it out of source control.

**PowerShell**

```powershell
$env:DISCORD_BOT_TOKEN = '<your bot token>'
java -cp "target/classes;target/dependency/*" com.ajay.blindchess.BlindChessBot
```

**Bash**

```bash
export DISCORD_BOT_TOKEN='<your bot token>'
java -cp "target/classes:target/dependency/*" com.ajay.blindchess.BlindChessBot
```

The bot registers its slash commands when it starts. Run `/start` in your server to begin a game.

## Configuration and saved games

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `DISCORD_BOT_TOKEN` | Required | Authenticates the bot with Discord. |
| `BLIND_CHESS_GAME_TIMEOUT_HOURS` | `168` (7 days) | Inactivity threshold for closing active games. Use a positive whole number. |
| `BLIND_CHESS_COMPLETED_RETENTION_DAYS` | `30` | Days before an inactive game is eligible for archival. Use a nonnegative whole number. |

The bot checks for expired games and games eligible for archival every 10 minutes. Expiry closes the game without assigning a winner.

Game state is saved under `data/` relative to the bot's working directory. Launch from the same directory each time to reuse your saved games.

| File | Purpose |
| --- | --- |
| `data/games.json` | Saved game state, including move history and board reveals. |
| `data/games.json.bak` | Last known valid primary save, used to recover when the primary file is missing or invalid. |
| `data/games-archive.json` | Archived completed games. |

Logging uses SLF4J Simple at INFO by default. See [`simplelogger.properties`](src/main/resources/simplelogger.properties) for the log format and level.

## Run the tests

```sh
mvn clean test
```

The tests run without a Discord token. Persistence tests use `target/data/` for their fixtures.
