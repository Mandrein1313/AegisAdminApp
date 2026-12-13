package com.dev.ministudio;

import android.app.Activity;
import android.view.View;
import android.webkit.WebView;
import android.widget.TextView;

import org.json.JSONArray;

public class OverviewStatsManager {

    private final Activity activity;
    private final WebView webView;

    private TextView tvUsersCount;
    private TextView tvOrdersCount;
    private TextView tvServersStatus;
    private TextView tvLogPolicy;

    public OverviewStatsManager(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
        bindViews();
    }

    private void bindViews() {
        View grid = activity.findViewById(R.id.adminOverviewGrid);
        if (grid == null) return;

        tvUsersCount = grid.findViewById(R.id.tvOverviewUsersCount);
        tvOrdersCount = grid.findViewById(R.id.tvOverviewOrdersCount);
        tvServersStatus = grid.findViewById(R.id.tvOverviewServersStatus);
        tvLogPolicy = grid.findViewById(R.id.tvOverviewLogPolicy);

        View cardUsers = grid.findViewById(R.id.cardUsersCount);
        View cardOrders = grid.findViewById(R.id.cardOrdersCount);
        View cardServers = grid.findViewById(R.id.cardServersStatus);
        View cardPolicy = grid.findViewById(R.id.cardLogPolicy);

        if (cardUsers != null) {
            cardUsers.setOnClickListener(v -> {
                if (activity instanceof MainActivity) {
                    ((MainActivity) activity).openUsersPanelFromOverview();
                }
            });
        }
        if (cardOrders != null) {
            cardOrders.setOnClickListener(v -> {
                if (activity instanceof MainActivity) {
                    ((MainActivity) activity).openTopupsPanelFromOverview();
                }
            });
        }
        if (cardServers != null) {
            cardServers.setOnClickListener(v -> refreshStats());
        }
        if (cardPolicy != null) {
            cardPolicy.setOnClickListener(v -> {
                if (activity instanceof MainActivity) {
                    ((MainActivity) activity).openLogsPanelFromOverview();
                }
            });
        }
    }

    public void refreshStats() {
        if (tvServersStatus != null) {
            tvServersStatus.setText("4 / 4 Nodes");
        }
        if (tvLogPolicy != null) {
            tvLogPolicy.setText("เปิดใช้งาน (≥ 90 วัน)");
        }
        loadUsersCount();
        loadOrdersCount();
    }

    private void loadUsersCount() {
        String url = SupabaseAdminClient.SUPABASE_URL + "/rest/v1/profiles?select=id&limit=1000";
        SupabaseAdminClient.requestAsync(webView, url, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    if (tvUsersCount == null) return;
                    if (err == null && status >= 200 && status < 300 && resp != null) {
                        try {
                            JSONArray arr = new JSONArray(resp);
                            tvUsersCount.setText(arr.length() + " บัญชี");
                            return;
                        } catch (Exception ignored) {
                        }
                    }
                    tvUsersCount.setText("0 บัญชี");
                })
        );
    }

    private void loadOrdersCount() {
        String url = SupabaseAdminClient.SUPABASE_URL + "/rest/v1/topup_requests?select=id&limit=1000";
        SupabaseAdminClient.requestAsync(webView, url, "GET", null, null, (status, resp, err) ->
                activity.runOnUiThread(() -> {
                    if (tvOrdersCount == null) return;
                    if (err == null && status >= 200 && status < 300 && resp != null) {
                        try {
                            JSONArray arr = new JSONArray(resp);
                            tvOrdersCount.setText(arr.length() + " รายการ");
                            return;
                        } catch (Exception ignored) {
                        }
                    }
                    tvOrdersCount.setText("0 รายการ");
                })
        );
    }
}
