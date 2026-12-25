package dev.example.reputation.domain;

/** Whether a reputation ledger entry's counterpart is a settlement or another player. */
public enum TargetType {
    PLAYER,
    SETTLEMENT
}
