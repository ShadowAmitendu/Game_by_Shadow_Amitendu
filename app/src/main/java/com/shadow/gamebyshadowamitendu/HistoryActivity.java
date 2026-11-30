package com.shadow.gamebyshadowamitendu;

import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;

public class HistoryActivity extends AppCompatActivity {

    private ListView historyList;
    private View emptyStateCard;
    private Button clearHistoryBtn;
    private TabLayout tabLayout;
    private HistoryManager manager;
    private int currentTabPosition = 0; // 0 = Singleplayer, 1 = Multiplayer

    public abstract static class HistoryListItem {
        public static final int TYPE_HEADER = 0;
        public static final int TYPE_RECORD = 1;
        public abstract int getType();
    }

    public static class HeaderItem extends HistoryListItem {
        public final String monthYear;
        public HeaderItem(String monthYear) {
            this.monthYear = monthYear;
        }
        @Override
        public int getType() {
            return TYPE_HEADER;
        }
    }

    public static class RecordItem extends HistoryListItem {
        public final HistoryManager.MatchRecord record;
        public RecordItem(HistoryManager.MatchRecord record) {
            this.record = record;
        }
        @Override
        public int getType() {
            return TYPE_RECORD;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        try {
            setContentView(R.layout.activity_history);

            View root = findViewById(R.id.historyRoot);
            if (root != null) {
                ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                    Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                    v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                    return insets;
                });
            }

            historyList = findViewById(R.id.historyList);
            emptyStateCard = findViewById(R.id.emptyStateCard);
            clearHistoryBtn = findViewById(R.id.clearHistoryBtn);
            tabLayout = findViewById(R.id.historyTabLayout);
            manager = new HistoryManager(this);

            com.google.android.material.appbar.MaterialToolbar topAppBar = findViewById(R.id.topAppBar);
            if (topAppBar != null) {
                topAppBar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
            }

            if (tabLayout != null) {
                tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
                    @Override
                    public void onTabSelected(TabLayout.Tab tab) {
                        currentTabPosition = tab.getPosition();
                        loadHistory();
                    }

                    @Override
                    public void onTabUnselected(TabLayout.Tab tab) {}

                    @Override
                    public void onTabReselected(TabLayout.Tab tab) {}
                });
            }

            if (clearHistoryBtn != null) {
                clearHistoryBtn.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                        .setTitle("Clear History")
                        .setMessage("Are you sure you want to clear all match history records?")
                        .setPositiveButton("Clear", (dialog, which) -> {
                            manager.clearHistory();
                            loadHistory();
                        })
                        .setNegativeButton("Cancel", null)
                        .show());
            }

            loadHistory();
        } catch (Exception e) {
            Log.e("HistoryActivity", "Crash in onCreate", e);
            finish();
        }
    }

    private void loadHistory() {
        ArrayList<HistoryManager.MatchRecord> allRecords = manager.getMatchRecords();
        ArrayList<HistoryManager.MatchRecord> filteredRecords = new ArrayList<>();

        boolean filterSingleplayer = (currentTabPosition == 0);
        for (HistoryManager.MatchRecord r : allRecords) {
            if (r.isSinglePlayer == filterSingleplayer) {
                filteredRecords.add(r);
            }
        }

        if (filteredRecords.isEmpty()) {
            if (emptyStateCard != null) emptyStateCard.setVisibility(View.VISIBLE);
            if (historyList != null) historyList.setVisibility(View.GONE);
            if (clearHistoryBtn != null) clearHistoryBtn.setVisibility(View.GONE);
        } else {
            if (emptyStateCard != null) emptyStateCard.setVisibility(View.GONE);
            if (historyList != null) {
                historyList.setVisibility(View.VISIBLE);

                ArrayList<HistoryListItem> items = new ArrayList<>();
                String currentMonth = "";
                for (HistoryManager.MatchRecord record : filteredRecords) {
                    String monthCategory = record.getMonthCategory();
                    if (!monthCategory.equalsIgnoreCase(currentMonth)) {
                        currentMonth = monthCategory;
                        items.add(new HeaderItem(currentMonth));
                    }
                    items.add(new RecordItem(record));
                }

                historyList.setAdapter(new HistoryAdapter(items));
            }
            if (clearHistoryBtn != null) clearHistoryBtn.setVisibility(View.VISIBLE);
        }
    }

    private void showBoardBottomSheet(HistoryManager.MatchRecord record) {
        try {
            BottomSheetDialog bottomSheetDialog = new BottomSheetDialog(this);
            View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_match_board, null);

            TextView titleTxt = sheetView.findViewById(R.id.dialogResultTitle);
            TextView dateTimeTxt = sheetView.findViewById(R.id.dialogMatchDateTime);
            TicTacToeBoard boardView = sheetView.findViewById(R.id.dialogTicTacToeBoard);
            Button closeBtn = sheetView.findViewById(R.id.dialogCloseBtn);

            if (titleTxt != null) {
                titleTxt.setText(record.result);
                if ("VICTORY".equalsIgnoreCase(record.result)) {
                    titleTxt.setTextColor(Color.parseColor("#4CAF50"));
                } else if ("DEFEAT".equalsIgnoreCase(record.result)) {
                    titleTxt.setTextColor(Color.parseColor("#E91E63"));
                } else {
                    titleTxt.setTextColor(Color.parseColor("#FF9800"));
                }
            }

            if (dateTimeTxt != null) {
                dateTimeTxt.setText(record.getFormattedDateTime());
            }

            if (boardView != null) {
                boardView.setReadOnlyBoard(record.boardState, record.winType);
            }

            if (closeBtn != null) {
                closeBtn.setOnClickListener(v -> bottomSheetDialog.dismiss());
            }

            bottomSheetDialog.setContentView(sheetView);
            bottomSheetDialog.show();
        } catch (Exception e) {
            Log.e("HistoryActivity", "Failed to show board bottom sheet", e);
        }
    }

    private class HistoryAdapter extends BaseAdapter {
        private final ArrayList<HistoryListItem> list;

        public HistoryAdapter(ArrayList<HistoryListItem> list) {
            this.list = list;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return list.get(position).getType();
        }

        @Override
        public int getCount() {
            return list.size();
        }

        @Override
        public Object getItem(int position) {
            return list.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            int viewType = getItemViewType(position);

            if (viewType == HistoryListItem.TYPE_HEADER) {
                if (convertView == null) {
                    convertView = LayoutInflater.from(HistoryActivity.this)
                            .inflate(R.layout.item_history_header, parent, false);
                }
                HeaderItem header = (HeaderItem) list.get(position);
                TextView headerTxt = convertView.findViewById(R.id.historyMonthHeader);
                if (headerTxt != null) {
                    headerTxt.setText(header.monthYear.toUpperCase());
                }
                return convertView;
            } else {
                if (convertView == null) {
                    convertView = LayoutInflater.from(HistoryActivity.this)
                            .inflate(R.layout.item_history_record, parent, false);
                }

                RecordItem recordItem = (RecordItem) list.get(position);
                HistoryManager.MatchRecord record = recordItem.record;

                TextView dateTimeTxt = convertView.findViewById(R.id.historyDateTime);
                TextView badgeTxt = convertView.findViewById(R.id.historyResultBadge);

                if (dateTimeTxt != null) {
                    dateTimeTxt.setText(record.getFormattedDateTime());
                }

                if (badgeTxt != null) {
                    badgeTxt.setText(record.result);
                    if ("VICTORY".equalsIgnoreCase(record.result)) {
                        badgeTxt.setTextColor(Color.parseColor("#4CAF50"));
                    } else if ("DEFEAT".equalsIgnoreCase(record.result)) {
                        badgeTxt.setTextColor(Color.parseColor("#E91E63"));
                    } else {
                        badgeTxt.setTextColor(Color.parseColor("#FF9800"));
                    }
                }

                convertView.setOnClickListener(v -> showBoardBottomSheet(record));

                return convertView;
            }
        }
    }
}
