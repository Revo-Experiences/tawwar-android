package dev.claude.hello;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

public class Main extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView t = new TextView(this);
        t.setText("أهلا! التطبيق ده اتبنى على السحابة 👋");
        t.setTextSize(28);
        t.setGravity(Gravity.CENTER);
        setContentView(t);
    }
}
