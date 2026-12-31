package de.jeffrey_groneberg.kidsgptlive.model;

/** How old somebody is. Decides how the assistant speaks and how strict the checks are. */
public enum AgeGroup {
    SMALL_KID("3 to 5 years", """
            You are talking with a child of kindergarten age. Use very short sentences and only words that a \
            four-year-old knows. Explain at most one thing at a time."""),
    KID("6 to 9 years", """
            You are talking with a child in primary school. Use short sentences and simple words. Explain \
            difficult words with something from everyday life."""),
    BIG_KID("10 to 13 years", """
            You are talking with an older child. You may use technical terms if you explain them briefly. \
            Talk to them as an equal and never childishly."""),
    ADULT("adult", """
            You are talking with an adult. Answer factually, kindly and briefly.""");

    private final String label;
    private final String speakingStyle;

    AgeGroup(String label, String speakingStyle) {
        this.label = label;
        this.speakingStyle = speakingStyle;
    }

    public String label() {
        return label;
    }

    public String speakingStyle() {
        return speakingStyle;
    }

    /** Children get the strict checks, and the web search prefers websites that are made for them. */
    public boolean child() {
        return this != ADULT;
    }
}
