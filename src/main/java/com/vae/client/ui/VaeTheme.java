package com.vae.client.ui;

/**
 * Dark Deepslate Workshop palette:
 * - Solid warm charcoal / deepslate stone surfaces (zero cool-blue frosted glass)
 * - Tactile 3D pixel-bevel light & shadow steps modeled after vanilla Minecraft GUIs
 * - Burnished forged-brass accents for active controls, focus states, and primary actions
 */
public final class VaeTheme {
    // Backdrop darkening behind windows (warm charcoal scrim, no frosted-glass blur)
    public static final int BACKDROP_TOP = 0x94110F0D;
    public static final int BACKDROP_BOT = 0xC40B0A08;
    public static final int MODAL_DIM = 0xB80A0908;

    // Solid opaque warm charcoal & deepslate stone surfaces
    public static final int BG_WINDOW = 0xFF282624;
    public static final int BG_HEADER = 0xFF211F1D;
    public static final int BG_WELL = 0xFF1A1816;
    public static final int BG_SLOT = 0xFF1D1B19;
    public static final int BG_INPUT = 0xFF161412;
    public static final int BG_ROW = 0xFF252320;
    public static final int BG_ROW_ALT = 0xFF211F1D;
    public static final int BG_ROW_HOVER = 0xFF332F2B;
    public static final int BG_FLOATING = 0xFF2C2926;

    // Raised 3D carved-stone controls
    public static final int BG_CONTROL = 0xFF36322E;
    public static final int BG_CONTROL_HOVER = 0xFF443F3A;
    public static final int BG_CONTROL_DISABLED = 0xFF23211F;

    // 3D Pixel Bevel edges (outer ink + top-left light + bottom-right shadow)
    public static final int BORDER_OUTER = 0xFF100E0D;
    public static final int BEVEL_LIGHT = 0xFF4B4640;
    public static final int BEVEL_DARK = 0xFF161412;
    public static final int BEVEL_CORNER = 0xFF2D2A26;
    public static final int BTN_LIGHT = 0xFF544E47;
    public static final int BTN_HOVER_LIGHT = 0xFF665F56;
    public static final int BTN_DARK = 0xFF1F1D1B;
    public static final int INSET_DARK = 0xFF110F0E;
    public static final int INSET_LIGHT = 0xFF3E3A35;
    public static final int INSET_CORNER = 0xFF24221F;
    public static final int DIVIDER_DARK = 0xFF171513;
    public static final int DIVIDER_LIGHT = 0xFF3A3632;
    public static final int ROW_SEPARATOR = 0xFF2D2A27;

    // Forged Brass accents (primary CTA, selected plates, rivets, focus rim)
    public static final int BRASS_FILL = 0xFFC59645;
    public static final int BRASS_HOVER = 0xFFD6A857;
    public static final int BRASS_LIGHT = 0xFFE9CA84;
    public static final int BRASS_DARK = 0xFF7A5922;
    public static final int BRASS_SELECTED = 0xFF463924;
    public static final int BRASS_SEL_HOVER = 0xFF56462D;
    public static final int BRASS_SEL_LIGHT = 0xFF6D5838;
    public static final int BRASS_SEL_DARK = 0xFF2B2214;
    public static final int BRASS_BORDER = 0xFFB88A3D;
    public static final int BRASS_TEXT = 0xFFE3BE75;

    // Semantic workshop tones (muted sage, forge ember, warm amber, muted amethyst, copper)
    public static final int ACCENT_GREEN = 0xFF82C478;
    public static final int BG_SUCCESS = 0xFF253624;
    public static final int BG_SUCCESS_HOVER = 0xFF2F452E;
    public static final int BG_SUCCESS_LIGHT = 0xFF3F5C3D;
    public static final int BG_SUCCESS_DARK = 0xFF172216;

    public static final int ACCENT_RED = 0xFFD97268;
    public static final int BG_DANGER = 0xFF3A2321;
    public static final int BG_DANGER_HOVER = 0xFF4B2D2A;
    public static final int BG_DANGER_LIGHT = 0xFF5B3834;
    public static final int BG_DANGER_DARK = 0xFF241413;
    public static final int DANGER_SOLID_LIGHT = 0xFFEE9A92;
    public static final int DANGER_SOLID_DARK = 0xFF8C3F38;

    public static final int ACCENT_GOLD = 0xFFE0B25A;
    public static final int BG_WARNING = 0xFF3D311E;
    public static final int BG_WARNING_HOVER = 0xFF4D3E26;
    public static final int BG_WARNING_LIGHT = 0xFF5E4C2F;
    public static final int BG_WARNING_DARK = 0xFF261E12;

    public static final int ACCENT_PURPLE = 0xFFB896D8;
    public static final int BG_PURPLE = 0xFF33283D;
    public static final int BG_PURPLE_HOVER = 0xFF42344F;
    public static final int BG_PURPLE_LIGHT = 0xFF554266;
    public static final int BG_PURPLE_DARK = 0xFF1F1826;
    public static final int BORDER_PURPLE = 0xFF9373B8;

    public static final int ACCENT_COPPER = 0xFFD49A6A;

    // Scrollbar
    public static final int SCROLL_TRACK = 0xFF141211;
    public static final int SCROLL_THUMB = 0xFF4B4640;
    public static final int SCROLL_THUMB_HOVER = 0xFF625B53;
    public static final int SCROLL_THUMB_DRAG = 0xFFC59645;

    // Authentic Minecraft item tooltip preview (used strictly for the in-game tooltip preview)
    public static final int BG_TOOLTIP_MC = 0xF4100014;
    public static final int BORDER_TOOLTIP_MC_TOP = 0xB85A18FF;
    public static final int BORDER_TOOLTIP_MC_BOT = 0xB82C007F;

    // Warm parchment & stone typography
    public static final int TEXT_PRIMARY = 0xFFF2ECE2;
    public static final int TEXT_SECONDARY = 0xFFC6BDB2;
    public static final int TEXT_MUTED = 0xFF948B80;
    public static final int TEXT_DISABLED = 0xFF635D56;
    public static final int TEXT_DARK = 0xFF1A140A;
    public static final int TEXT_SHADOW = 0x88100E0C;

    private VaeTheme() {
    }
}
