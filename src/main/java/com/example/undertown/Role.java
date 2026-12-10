package com.example.undertown;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;
import net.minecraft.village.VillagerProfession;

/** Every kind of resident. Quest roles carry an upgrade; MAYOR and MERCHANT do not. */
public enum Role {
    MAYOR(VillagerProfession.CARTOGRAPHER, null, null, 0,
        new String[]{"Mayor Pebblewick", "Mayor Dunwick Grub", "Mayor Nettle", "Mayor Hollis Mud"},
        "", "",
        new String[]{
            "I was elected unanimously. There were four voters, and two of them were me.",
            "Welcome to the Undertown! Population: us. Mind the damp.",
            "We don't say 'forgotten'. We say 'pleasantly unvisited'."}),

    MERCHANT(VillagerProfession.SHEPHERD, null, null, 0,
        new String[]{"Barnaby Two-Coins", "Marla the Mole", "Dusty Pete", "Fenwick of the Stalls"},
        "", "",
        new String[]{
            "Everything's fresh! Well. Everything's damp. Same thing down here.",
            "I once sold a pickaxe to a man who was already holding a pickaxe. Business!",
            "Psst. If a wall sounds hollow, it's either a secret or a bad wall."}),

    SMITH(VillagerProfession.ARMORER, Upgrade.IRON_WATCH, Items.IRON_INGOT, 24,
        new String[]{"Cinder", "Old Hammerhand", "Ferrous Fran", "Anvil Ansel"},
        "The forge went cold the day the surface forgot about us. Bring me %d %s and I'll fire it up again. Your village up top will get iron guardians out of it.",
        "Hear that roar? That's a forge with a purpose! Two golems are marching up to guard your village.",
        new String[]{
            "I talk to the anvil. It's a great listener. Terrible advice.",
            "Hot metal is just metal with ambition.",
            "Don't touch that. Or do. I'm a smith, not your mother."}),

    FARMER(VillagerProfession.FARMER, Upgrade.BOUNTIFUL_HARVEST, Items.BONE_MEAL, 16,
        new String[]{"Mossy Morris", "Sporadic Sue", "Truffle", "Fungal Fergus"},
        "My spores are sulking. %d %s would cheer them up, and the fields above will sprout like gossip.",
        "The mushrooms are blooming! Your village's crops will never be the same.",
        new String[]{
            "I name every mushroom. That one's Kevin.",
            "Fungi don't need sun. Fungi need *respect*.",
            "If it glows, don't eat it. If it glows and winks, definitely don't."}),

    LAMPLIGHTER(VillagerProfession.FLETCHER, Upgrade.LIT_STREETS, Items.GLOWSTONE_DUST, 12,
        new String[]{"Wick", "Glimmer Gertie", "Candlewick Carl", "Lumen Lou"},
        "I've run out of glow. Find me %d %s and I'll light every path in the village above.",
        "Let there be light! The streets up there are about to look very fancy.",
        new String[]{
            "Darkness isn't scary. Darkness is just light that's taking a nap.",
            "I have 114 lanterns and 113 of them have names.",
            "Never trust a torch that flickers on purpose."}),

    LIBRARIAN(VillagerProfession.LIBRARIAN, Upgrade.FAIR_PRICES, Items.BOOK, 12,
        new String[]{"Quill", "Dusty Dorothea", "Inkblot Ivan", "Page-Turner Pru"},
        "Half my collection is blank. Bring me %d %s and I'll write a price guide no trader above can argue with.",
        "Wonderful! Prices up there are about to get a whole lot fairer.",
        new String[]{
            "Shh. The books are asleep.",
            "I've read everything down here. Twice. The gravel section was a slog.",
            "Overdue fines are paid in gossip."}),

    HERBALIST(VillagerProfession.CLERIC, Upgrade.HOSPICE, Items.GOLDEN_CARROT, 8,
        new String[]{"Sister Fern", "Brother Thistle", "Moss-Mother Ada", "Hemlock Hal"},
        "A little gold and a lot of carrot. Bring me %d %s and I'll set up a hospice for the village above.",
        "Blessed be the carrot! Anyone resting in your village will mend faster now.",
        new String[]{
            "Every ailment is just a plant you haven't met yet.",
            "That bubbling? Entirely normal. Probably.",
            "I talk to the moss. The moss is judgmental."});

    public final VillagerProfession profession;
    public final Upgrade upgrade;
    public final Item item;
    public final int count;
    public final String[] names;
    public final String pitch;
    public final String thanks;
    public final String[] idle;

    Role(VillagerProfession profession, Upgrade upgrade, Item item, int count,
         String[] names, String pitch, String thanks, String[] idle) {
        this.profession = profession;
        this.upgrade = upgrade;
        this.item = item;
        this.count = count;
        this.names = names;
        this.pitch = pitch;
        this.thanks = thanks;
        this.idle = idle;
    }

    private static void t(TradeOfferList l, Item buy, int bn, Item sell, int sn, int uses) {
        l.add(new TradeOffer(new TradedItem(buy, bn), new ItemStack(sell, sn), uses, 0, 0.05f));
    }

    /** Fills a resident's own trade list (replaces vanilla villager trades). */
    public void stock(TradeOfferList l) {
        Item E = Items.EMERALD;
        switch (this) {
            case MERCHANT -> {
                t(l, E, 1, Items.TORCH, 16, 16);
                t(l, E, 1, Items.MUSHROOM_STEW, 2, 12);
                t(l, Items.COAL, 16, E, 1, 12);
                t(l, E, 2, Items.GLOW_BERRIES, 6, 12);
                t(l, E, 3, Items.NAME_TAG, 1, 3);
                t(l, E, 6, Items.SPYGLASS, 1, 3);
            }
            case SMITH -> {
                t(l, Items.IRON_INGOT, 4, E, 1, 16);
                t(l, E, 3, Items.IRON_PICKAXE, 1, 4);
                t(l, E, 3, Items.IRON_SWORD, 1, 4);
                t(l, E, 4, Items.SHIELD, 1, 3);
                t(l, E, 6, Items.IRON_CHESTPLATE, 1, 2);
            }
            case FARMER -> {
                t(l, E, 1, Items.BONE_MEAL, 8, 16);
                t(l, E, 1, Items.RED_MUSHROOM, 6, 12);
                t(l, Items.BROWN_MUSHROOM, 10, E, 1, 12);
                t(l, E, 3, Items.SHROOMLIGHT, 1, 6);
            }
            case LAMPLIGHTER -> {
                t(l, E, 1, Items.LANTERN, 2, 12);
                t(l, E, 2, Items.SOUL_LANTERN, 2, 8);
                t(l, E, 1, Items.CANDLE, 4, 12);
                t(l, E, 2, Items.GLOWSTONE, 2, 8);
                t(l, E, 4, Items.SEA_LANTERN, 2, 6);
            }
            case LIBRARIAN -> {
                t(l, Items.PAPER, 24, E, 1, 12);
                t(l, E, 2, Items.COMPASS, 1, 4);
                t(l, E, 2, Items.LECTERN, 1, 4);
                t(l, E, 3, Items.BOOKSHELF, 1, 6);
                t(l, E, 4, Items.EXPERIENCE_BOTTLE, 3, 8);
            }
            case HERBALIST -> {
                t(l, E, 2, Items.GOLDEN_CARROT, 4, 12);
                t(l, E, 3, Items.HONEY_BOTTLE, 2, 8);
                t(l, E, 2, Items.MOSS_BLOCK, 4, 12);
                t(l, E, 5, Items.GOLDEN_APPLE, 1, 3);
            }
            default -> {}
        }
    }
}
