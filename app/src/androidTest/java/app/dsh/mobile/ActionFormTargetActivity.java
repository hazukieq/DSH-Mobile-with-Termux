package app.dsh.mobile;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Test APK only: redraws a local form after each click and exposes DOM observations on loopback. */
public final class ActionFormTargetActivity extends Activity {
    public static final int PORT = 19283;
    private WebView web;
    private ServerSocket server;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        setContentView(web);
        web.loadDataWithBaseURL("https://fixture.invalid/", HTML, "text/html", "UTF-8", null);
        new Thread(() -> {
            try {
                server = new ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"));
                while (!server.isClosed()) {
                    try (Socket socket = server.accept()) {
                        socket.setSoTimeout(5000);
                        BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                        String request = reader.readLine();
                        String line;
                        while ((line = reader.readLine()) != null && !line.isEmpty()) { }
                        String expression = request != null && request.startsWith("POST /reset ")
                            ? "(resetFixture(),fixtureState())"
                            : request != null && request.startsWith("POST /scroll ") ? "prepareScroll()" : "fixtureState()";
                        byte[] body = observe(expression).toString().getBytes(StandardCharsets.UTF_8);
                        String headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
                            + body.length + "\r\nConnection: close\r\n\r\n";
                        socket.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));
                        socket.getOutputStream().write(body);
                    }
                }
            } catch (Exception error) {
                if (!isFinishing()) android.util.Log.e("ActionFormFixture", "fixture server", error);
            }
        }, "action-form-fixture").start();
    }

    private JSONObject observe(String expression) throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        AtomicReference<JSONObject> result = new AtomicReference<>();
        runOnUiThread(() -> web.evaluateJavascript("JSON.stringify(" + expression + ")", encoded -> {
                try {
                    Object decoded = new JSONTokener(encoded).nextValue();
                    JSONObject value = new JSONObject((String) decoded);
                    int[] origin = new int[2];
                    web.getLocationOnScreen(origin);
                    value.put("originX", origin[0]); value.put("originY", origin[1]);
                    value.put("viewWidth", web.getWidth()); value.put("appUid", android.os.Process.myUid());
                    result.set(value);
                } catch (Exception error) {
                    result.set(new JSONObject());
                } finally { ready.countDown(); }
            }));
        if (!ready.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("DOM observation timed out");
        return result.get();
    }

    @Override public void onDestroy() {
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        web.destroy();
        super.onDestroy();
    }

    private static final String HTML = "<!doctype html><meta name='viewport' content='width=device-width,initial-scale=1'>"
        + "<style>body{font:18px sans-serif;margin:20px}label{display:flex;align-items:center;height:80px;"
        + "margin:8px 0;background:#e8f0ff}input{width:32px;height:32px;margin:20px}"
        + "#probe{height:90px;background:#eee}#summary{padding:12px}</style>"
        + "<h2>DSH action regression</h2><div id='probe'>Gesture probe</div><div id='form'></div>"
        + "<div id='summary'></div><script>let mask=0,clicks=0,redraws=0,downs=0,ups=0,cancels=0;"
        + "function render(){document.getElementById('form').innerHTML=[0,1,2,3].map(i=>"
        + "`<label><input type='checkbox' data-i='${i}' ${mask&(1<<i)?'checked':''}>Option ${i+1}</label>`).join('');"
        + "document.getElementById('summary').textContent='Selected '+mask.toString(2).replace(/0/g,'').length;redraws++}"
        + "document.addEventListener('click',e=>{if(e.target.matches('input')){mask^=1<<Number(e.target.dataset.i);clicks++;render()}});"
        + "document.addEventListener('pointerdown',()=>downs++);document.addEventListener('pointerup',()=>ups++);"
        + "document.addEventListener('pointercancel',()=>cancels++);"
        + "document.addEventListener('contextmenu',e=>e.preventDefault());"
        + "function resetFixture(){document.body.style.minHeight='';scrollTo(0,0);mask=clicks=redraws=downs=ups=cancels=0;render()}"
        + "function prepareScroll(){resetFixture();document.body.style.minHeight=(innerHeight*3)+'px';return fixtureState()}"
        + "function fixtureState(){return {mask,clicks,redraws,downs,ups,cancels,width:innerWidth,height:innerHeight,scrollY,"
        + "checked:[...document.querySelectorAll('input')].map(e=>e.checked),"
        + "rects:[...document.querySelectorAll('input,#probe')].map(e=>{let r=e.getBoundingClientRect();"
        + "return {id:e.id||e.dataset.i,x:r.x+r.width/2,y:r.y+r.height/2}})}}resetFixture();</script>";
}
