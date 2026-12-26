package tw.nekomimi.nekogram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.R;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/**
 * 苹果样式功能分区：苹果基础样式开关（默认开启，持久化在 NekoConfig）。
 * 开启时聊天页顶部标题栏与底部输入栏使用苹果版 Telegram 的
 * 圆角胶囊毛玻璃样式；关闭恢复原黄昏玻璃样式。重新进入聊天后生效。
 */
public class HuanghunAppleStyleActivity extends BaseNekoSettingsActivity {

    private int headerRow;
    private int basicStyleRow;
    private int infoRow;
    private int endRow;

    @Override
    protected void updateRows() {
        super.updateRows();
        headerRow = addRow(NekoConfig.huanghunAppleStyle.getKey());
        basicStyleRow = addRow();
        infoRow = addRow();
        endRow = addRow();
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.hfd_apple);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == basicStyleRow) {
            NekoConfig.huanghunAppleStyle.toggleConfigBool();
            ((TextCheckCell) view).setChecked(NekoConfig.huanghunAppleStyle.Bool());
        }
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getItemViewType() == TYPE_CHECK;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == headerRow) {
                return TYPE_HEADER;
            } else if (position == basicStyleRow) {
                return TYPE_CHECK;
            } else if (position == infoRow) {
                return TYPE_INFO_PRIVACY;
            }
            return TYPE_SHADOW;
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_HEADER:
                    ((HeaderCell) holder.itemView).setText(getString(R.string.hfd_apple));
                    break;
                case TYPE_CHECK:
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    cell.setTextAndCheck(getString(R.string.hfd_apple_basic),
                            NekoConfig.huanghunAppleStyle.Bool(), false);
                    break;
                case TYPE_INFO_PRIVACY:
                    ((TextInfoPrivacyCell) holder.itemView).setText(getString(R.string.hfd_apple_basic_info));
                    break;
                default:
                    break;
            }
        }
    }
}
