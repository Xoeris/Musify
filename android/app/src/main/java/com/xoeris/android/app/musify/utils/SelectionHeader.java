package com.xoeris.android.app.musify.utils;

import com.xoeris.android.app.musify.R;

import xime.media.ui.ListSelection;
import xime.ui.menu.FooterMenu;
import xime.ui.menu.HeaderMenu;

/**
 * Connects the multi selection of a list to the header.
 *
 * <p>While the list is picking rows the header folds down to its small form
 * and says how many rows are picked. The back button then puts the list back
 * the way it was instead of leaving the screen.
 *
 * <p>Every list of the app that can pick rows uses this, so the behaviour is
 * the same everywhere.
 */
public class SelectionHeader {

    private final ListSelection selection;
    private final HeaderMenu header;
    private final String title;
    private FooterMenu footer;
    private int selectionMenu = 0;
    /** The glass bar with the actions, shown above the footer only while rows are picked. */
    private FloatingActionBar actionBar;
    private int normalMenu = 0;
    /** Set on screens whose own options float above the main bar; they stay on offer outside a selection too. */
    private FooterMenu.OnItemSelectedListener screenActions;

    public SelectionHeader(HeaderMenu header, ListSelection selection, String title) {
        this.header = header;
        this.selection = selection;
        this.title = title;
        this.selection.addListener(new ListSelection.Listener() {
            @Override
            public void onSelectionModeChanged(boolean active) {
                final HeaderMenu h = SelectionHeader.this.header;
                if (h != null) {
                    // The small form of the header carries the back button,
                    // which is what leaves the selection.
                    h.setFixedCollapsed(active);
                    if (!active) {
                        h.setCollapsed(false);
                        h.setTitle(SelectionHeader.this.title);
                    }
                }
                // The actions for the picked rows get their own bar; the
                // footer stays as it is.
                final FooterMenu main = SelectionHeader.this.footer;
                if (main == null) return;
                final FooterMenu.OnItemSelectedListener own = SelectionHeader.this.screenActions;
                if (own != null) {
                    SelectionHeader.this.actionBar.show(active
                            ? SelectionHeader.this.selectionMenu : SelectionHeader.this.normalMenu, own);
                } else if (active) {
                    SelectionHeader.this.actionBar.show(SelectionHeader.this.selectionMenu,
                            item -> main.getOnItemSelectedListener() != null
                                    && main.getOnItemSelectedListener().onNavigationItemSelected(item));
                } else {
                    SelectionHeader.this.actionBar.hide();
                }
            }

            @Override
            public void onSelectionCountChanged(int count) {
                final HeaderMenu h = SelectionHeader.this.header;
                if (h == null || !SelectionHeader.this.selection.isActive()) return;
                h.setTitle(h.getContext().getString(R.string.x_selected, count));
            }
        });
    }

    /**
     * Shows the actions of the picked rows in a bar above the footer.
     *
     * @param footer        The bar at the bottom of the screen.
     * @param normalMenu    The screen's own options, used with {@link #withScreenActions}.
     * @param selectionMenu The actions offered while rows are picked.
     */
    public SelectionHeader withFooter(FooterMenu footer, int normalMenu, int selectionMenu) {
        this.footer = footer;
        this.normalMenu = normalMenu;
        this.actionBar = new FloatingActionBar(footer);
        this.selectionMenu = selectionMenu;
        return this;
    }

    /**
     * Floats the screen's own options above the main bar, swapping to the selection's actions while rows are picked.
     * {@code actions} handles both sets.
     */
    public void withScreenActions(FooterMenu.OnItemSelectedListener actions) {
        this.screenActions = actions;
        this.actionBar.show(isActive() ? this.selectionMenu : this.normalMenu, actions);
    }

    /** Changes the icon and title of one of the floating options. */
    public void setActionItem(int id, int icon, CharSequence title) {
        if (this.actionBar != null) this.actionBar.setItem(id, icon, title);
    }

    /** True while the list is picking rows. */
    public boolean isActive() {
        return this.selection.isActive();
    }

    /**
     * Leaves the selection.
     *
     * @return true when there was a selection to leave, so the caller knows
     *         it should not go on to leave the screen.
     */
    public boolean leave() {
        if (!this.selection.isActive()) return false;
        this.selection.stop();
        return true;
    }
}
