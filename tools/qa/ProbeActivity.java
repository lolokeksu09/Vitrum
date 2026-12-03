package qa.vitrum.probe;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.ByteArrayOutputStream;

public class ProbeActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String nonce=getIntent().getStringExtra("nonce");
        TextView output=new TextView(this);
        output.setTextSize(22);
        output.setPadding(24,72,24,24);
        output.setText("Waiting "+nonce);
        setContentView(output);
        new Thread(() -> {
            String result="FAIL "+nonce;
            HttpURLConnection conn=null;
            try {
                conn=(HttpURLConnection)new URL("http://203.0.113.77:19092/qa/"+nonce).openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setInstanceFollowRedirects(false);
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                try(java.io.InputStream in=conn.getInputStream()) {
                    byte[] buf=new byte[128];
                    int n; while((n=in.read(buf))!=-1) {
                        bytes.write(buf,0,n);
                        if(bytes.size()>256) throw new Exception("Oversized response");
                    }
                }
                if(conn.getResponseCode()==200 && bytes.toString("UTF-8").equals("QA-VITRUM-"+nonce)) result="PASS "+nonce;
            } catch(Exception ignored) {
            } finally { if(conn!=null) conn.disconnect(); }
            String status=result;
            runOnUiThread(() -> output.setText(status));
        }).start();
    }
}
