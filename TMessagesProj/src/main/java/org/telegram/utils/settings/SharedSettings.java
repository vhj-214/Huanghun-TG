package org.telegram.utils.settings;

import org.telegram.ui.ActionBar.SimpleActionBarDoneButton;

/** Minimal shared settings required by the official SimpleActionBar components. */
public final class SharedSettings {
    public static final EnumSetting<SimpleActionBarDoneButton.Style> headerDoneButtonStyle =
            EnumSetting.of("header_done_button_style", SimpleActionBarDoneButton.Style.GLASS);
    public static final EnumSetting<SimpleActionBarDoneButton.Shape> headerDoneButtonShape =
            EnumSetting.of("header_done_button_shape", SimpleActionBarDoneButton.Shape.TEXT);
    private SharedSettings() { }
}
