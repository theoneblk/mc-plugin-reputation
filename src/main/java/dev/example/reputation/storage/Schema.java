package dev.example.reputation.storage;

import java.util.List;

/** The tables of this plugin's database. */
final class Schema {

    /** The tables of the first release. Never change them; add an upgrade instead. */
    static final List<String> TABLES = List.of(
            "CREATE TABLE IF NOT EXISTS categories (id VARCHAR(64) NOT NULL PRIMARY KEY, "
                    + "display_name VARCHAR(255) NOT NULL)",
            "CREATE TABLE IF NOT EXISTS ledger_entries (actor_id VARCHAR(36) NOT NULL, "
                    + "target_type VARCHAR(16) NOT NULL, target_id VARCHAR(255) NOT NULL, "
                    + "category_id VARCHAR(64) NOT NULL, score INT NOT NULL, "
                    + "last_updated BIGINT DEFAULT 0 NOT NULL, locked_until BIGINT DEFAULT 0 NOT NULL, "
                    + "severe_streak INT DEFAULT 0 NOT NULL, last_severe BIGINT DEFAULT 0 NOT NULL, "
                    + "PRIMARY KEY (actor_id, target_type, target_id, category_id))",
            "CREATE TABLE IF NOT EXISTS history_entries (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                    + "actor_id VARCHAR(36) NOT NULL, target_type VARCHAR(16) NOT NULL, "
                    + "target_id VARCHAR(255) NOT NULL, category_id VARCHAR(64) NOT NULL, delta INT NOT NULL, "
                    + "cause VARCHAR(128) NOT NULL, created_at BIGINT NOT NULL)",
            "CREATE INDEX IF NOT EXISTS idx_history_target "
                    + "ON history_entries (target_type, target_id, created_at)",
            // settlements each player has ever entered, so that a first visit counts once
            "CREATE TABLE IF NOT EXISTS settlement_visits (player_id VARCHAR(36) NOT NULL, "
                    + "settlement_id VARCHAR(255) NOT NULL, PRIMARY KEY (player_id, settlement_id))",
            // emeralds that players have put on each other's heads
            "CREATE TABLE IF NOT EXISTS bounties (target_id VARCHAR(36) NOT NULL, "
                    + "placer_id VARCHAR(36) NOT NULL, emeralds INT NOT NULL, "
                    + "PRIMARY KEY (target_id, placer_id))",
            // how much of each daily limit players have used, so that a restart does not reset it
            "CREATE TABLE IF NOT EXISTS daily_counts (kind VARCHAR(32) NOT NULL, "
                    + "player_id VARCHAR(36) NOT NULL, settlement_id VARCHAR(255) NOT NULL, "
                    + "count_day BIGINT NOT NULL, used INT NOT NULL, "
                    + "PRIMARY KEY (kind, player_id, settlement_id))",
            // what players can still make amends for: each offense, what it still takes, and what it cost
            "CREATE TABLE IF NOT EXISTS amends (id BIGINT NOT NULL PRIMARY KEY, "
                    + "player_id VARCHAR(36) NOT NULL, settlement_id VARCHAR(255) NOT NULL, "
                    + "kind VARCHAR(32) NOT NULL, expires_at BIGINT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS amends_missing ("
                    + "amends_id BIGINT NOT NULL REFERENCES amends (id) ON DELETE CASCADE, line INT NOT NULL, "
                    + "thing BLOB NOT NULL, amount INT NOT NULL, PRIMARY KEY (amends_id, line))",
            "CREATE TABLE IF NOT EXISTS amends_cost ("
                    + "amends_id BIGINT NOT NULL REFERENCES amends (id) ON DELETE CASCADE, line INT NOT NULL, "
                    + "actor_id VARCHAR(36) NOT NULL, target_type VARCHAR(16) NOT NULL, "
                    + "target_id VARCHAR(255) NOT NULL, category_id VARCHAR(64) NOT NULL, delta INT NOT NULL, "
                    + "cause VARCHAR(255) NOT NULL, PRIMARY KEY (amends_id, line))");

    /** What later releases changed, oldest first. Only ever add to the end. */
    static final List<List<String>> UPGRADES = List.of(
            // bounties can be paid in money too
            List.of("ALTER TABLE bounties ADD COLUMN money BIGINT DEFAULT 0 NOT NULL"));

    private Schema() {
    }
}
