package com.example.undertown;

/** Permanent boosts the village above receives when an Undertown resident is helped. */
public enum Upgrade {
    IRON_WATCH("Iron Watch", "Two iron golems now guard the village."),
    BOUNTIFUL_HARVEST("Bountiful Harvest", "Crops around the village grow faster."),
    LIT_STREETS("Lamplit Streets", "Lanterns now line the village paths."),
    FAIR_PRICES("Fair Prices", "Everyone in the village gets Hero of the Village discounts."),
    HOSPICE("Undertown Hospice", "Players in the village slowly regenerate.");

    public final String title;
    public final String blurb;

    Upgrade(String title, String blurb) {
        this.title = title;
        this.blurb = blurb;
    }
}
