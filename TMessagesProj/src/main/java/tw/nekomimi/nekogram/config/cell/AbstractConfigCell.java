package tw.nekomimi.nekogram.config.cell;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.LocaleController;

import tw.nekomimi.nekogram.config.CellGroup;

public abstract class AbstractConfigCell {
    // can not be null!
    protected CellGroup cellGroup;

    // called by CellGroup.java
    public void bindCellGroup(CellGroup cellGroup) {
        this.cellGroup = cellGroup;
    }

    public abstract int getType();

    public abstract boolean isEnabled();

    public abstract void onBindViewHolder(RecyclerView.ViewHolder holder);

    /**
     * Settings titles are looked up by config key name at runtime
     * (LocaleController.getString(String) -> Resources.getIdentifier).
     * In shrinkResources builds (staging/release universal) strings that are
     * only referenced by name can be stripped, and some config keys have no
     * string resource at all; both used to produce a null title, so the row
     * showed only its switch with no label. Never return null/empty here:
     * fall back to a readable form of the key so the row is always labelled.
     */
    protected static String resolveTitle(String key) {
        return resolveTitle(key, null);
    }

    protected static String resolveTitle(String key, CharSequence customTitle) {
        if (customTitle != null && customTitle.length() > 0) {
            return customTitle.toString();
        }
        if (key == null || key.isEmpty()) {
            return "";
        }
        String value = null;
        try {
            value = LocaleController.getString(key);
        } catch (Throwable ignore) {
        }
        if (value != null && !value.isEmpty() && !value.startsWith("LOC_ERR")) {
            return value;
        }
        // Humanize the key: FolderNameAsTitle -> "Folder Name As Title".
        String spaced = key.replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ")
                .replaceAll("(?<=[A-Z])(?=[A-Z][a-z])", " ")
                .replace('_', ' ')
                .trim();
        return spaced.isEmpty() ? key : spaced;
    }
}
