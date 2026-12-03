package com.xoeris.android.app.musify.fragment;

/**
 * A screen whose list carries actions in the bar at the bottom.
 *
 * <p>While a list is picking rows the bar carries the actions for the picked
 * rows, and the host activity passes the actions it gets to the screen that
 * is showing.
 */
public interface SelectionActionHandler {

    /**
     * Acts on the picked rows.
     *
     * @param itemId The id of the action that was chosen.
     * @return true when the action was handled.
     */
    boolean onSelectionAction(int itemId);
}
