package com.tuanji.bookkeeping.fixture;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Synthetic result in the test APK's own process, read through Android's accessibility API. */
public final class PaymentResultActivity extends Activity {
    private boolean exitScheduled;

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        int exitMs = getIntent().getIntExtra("exitMs", 0);
        if (!hasFocus || exitScheduled || exitMs == 0) return;
        exitScheduled = true;
        long start = android.os.SystemClock.uptimeMillis();
        getWindow().getDecorView().postDelayed(() -> {
            setContentView(new FrameLayout(this));
            finish();
            android.util.Log.i("QHQuick", "order=" + getIntent().getIntExtra("order", 0)
                    + " visibleMs=" + (android.os.SystemClock.uptimeMillis() - start));
        }, exitMs);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        int order = getIntent().getIntExtra("order", 1);
        if (order == 13) {
            // Clickable multi-text card holding refund status + description must NOT exempt "退款".
            addLine(page, "支付成功", false);
            addLine(page, "¥18.50", false);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setClickable(true);
            addLine(card, "退款", false);
            addLine(card, "原路返回", false);
            page.addView(card);
            addLine(page, "完成", false);
            setContentView(page);
            return;
        }
        if (order == 14 || order >= 21) {
            String amount = order == 14 ? "0.01" : "0." + order;
            // Real Alipay personal QR result hierarchy: shallow clickable "回首页", payee "王五", parent-clickable "完成".
            addLine(page, "回首页", true);
            FrameLayout backDescription = new FrameLayout(this);
            backDescription.setContentDescription("回首页");
            page.addView(backDescription, 40, 40);
            FrameLayout hero = new FrameLayout(this);
            hero.setContentDescription("支付成功￥" + amount);
            LinearLayout heroInner = new LinearLayout(this);
            heroInner.setOrientation(LinearLayout.VERTICAL);
            addLine(heroInner, "支付成功", false);
            addLine(heroInner, amount, false);
            hero.addView(heroInner);
            page.addView(hero);
            addLine(page, "王五", false);
            addLine(page, "￥" + amount, false);
            addLine(page, "交易方式", false);
            addLine(page, "余额宝(转出资金付款)", false);
            FrameLayout doneWrap = new FrameLayout(this);
            doneWrap.setClickable(true);
            addLine(doneWrap, "完成", false);
            page.addView(doneWrap);
            setContentView(page);
            return;
        }
        String[] labels = {"支付成功", "实付金额 ￥28.50", "收款方 瑞幸咖啡",
                "订单号 QHTEST00000" + order, "完成"};
        if (order == 15) {
            labels = new String[]{"转账成功", "对方已收款¥1.00", "完成"};
        } else if (order == 16) {
            labels = new String[]{};
        } else if (order == 17 || order == 18) {
            labels = new String[]{"支付成功", "订单金额 ￥30.00", "实付金额"};
            if (order == 18) {
                page.postDelayed(() -> addLine(page, "￥0.18", false), 110);
            }
        } else if (order >= 10) {
            labels = new String[]{"支付", "成功", "订单金额 ￥30", "支付金额", "￥", "18.50",
                    "订单号 QHAUTO0000" + order, "申请退款",
                    order == 10 ? "退款成功" : order == 11 ? "确认付款" : "完成"};
        }
        for (String text : labels) {
            if (order == 12 && "申请退款".equals(text)) {
                // Alipay BirdNest pattern: clickable parent container wraps non-clickable TextView.
                FrameLayout buttonWrap = new FrameLayout(this);
                buttonWrap.setClickable(true);
                addLine(buttonWrap, text, false);
                page.addView(buttonWrap);
            } else {
                addLine(page, text, "申请退款".equals(text));
            }
        }
        setContentView(page);
        if (order == 12) {
            // Repeated content changes faster than the service debounce, even after the receipt appears.
            TextView timer = new TextView(this);
            page.addView(timer);
            timer.post(new Runnable() {
                int ticks = 60;
                @Override public void run() {
                    if (isFinishing() || isDestroyed()) return;
                    timer.setText("返回商家 " + ticks);
                    if (--ticks > 0) timer.postDelayed(this, 120);
                }
            });
        }
    }

    private void addLine(android.view.ViewGroup parent, String text, boolean clickable) {
        TextView line = new TextView(this);
        line.setText(text);
        line.setClickable(clickable);
        line.setTextSize(22);
        parent.addView(line);
    }
}
