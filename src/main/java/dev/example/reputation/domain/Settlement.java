package dev.example.reputation.domain;

/**
 * A settlement that WorldCore keeps.
 *
 * @param id its WorldCore id, which scores are stored under
 * @param displayName its name, which need not be unique
 * @param discovered whether WorldCore found it as a generated village, rather than someone setting it up
 */
public record Settlement(String id, String displayName, boolean discovered) {

    /** The name as one word, the way commands take it: "Old Camp" is {@code Old_Camp}. */
    public String commandName() {
        return displayName.replace(' ', '_');
    }
}
