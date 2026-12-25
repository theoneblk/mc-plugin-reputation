package dev.example.reputation.domain;

/** Splits a donation between working off hostility and gaining trust, taking only items that buy something. */
public final class DonationPolicy {

    private DonationPolicy() {
    }

    public record Plan(int itemsTaken, int hostilityPoints, int trustPoints) {

        public int points() {
            return hostilityPoints + trustPoints;
        }
    }

    /**
     * @param hostility the current hostility score, worked off first
     * @param trustRoom how much trust can still rise; 0 while it is locked or the daily limit is used up
     */
    public static Plan plan(int amountHeld, int itemsPerPoint, int hostility, int trustRoom) {
        int points = amountHeld / itemsPerPoint;
        int toHostility = Math.min(points, Math.max(0, hostility));
        int toTrust = Math.min(points - toHostility, Math.max(0, trustRoom));
        return new Plan((toHostility + toTrust) * itemsPerPoint, toHostility, toTrust);
    }
}
