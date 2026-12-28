package app.southstar21.extension.shared.bar;

/** What the round button beside the bar shows ({@link FloatingBar#setSide}). Doesn't change: hand over a new one. */
public final class BarSide {
    final BarIcon icon;
    final int color, ink;

    /**
     * @param color what it's filled with, the app's color for its main action
     * @param ink   the icon's color on that
     */
    public BarSide(BarIcon icon, int color, int ink) {
        this.icon = icon;
        this.color = color | 0xFF000000;
        this.ink = ink | 0xFF000000;
    }
}
