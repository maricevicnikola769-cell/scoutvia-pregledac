package rs.scoutvia.pregledac;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

// Scoutvia Pregledač za Android: pravi pregledač sa karticama i adresnom trakom.
// - Početna strana i pretraga idu na tvoj Scoutvia sajt (Internet pretraga).
// - Bilo koji sajt može da se otvori upisom adrese.
// - Kartice se pamte kad se aplikacija zatvori.
// - Most "ScoutviaAndroid" (čuvanje fajlova i PDF) radi SAMO na Scoutvia sajtu.
public class MainActivity extends Activity {
    static final String POCETNA = "https://scoutvia-b9661.web.app";
    static final String SCOUTVIA_HOST = "scoutvia-b9661.web.app";
    static final int IZBOR_FAJLA = 41;
    static final int PLAVA = Color.parseColor("#0b2a5b");
    static final int NARANDZASTA = Color.parseColor("#ff7a1a");

    final List<Kartica> kartice = new ArrayList<>();
    Kartica aktivna;
    FrameLayout sadrzaj;
    EditText adresa;
    TextView dugmeKartice;
    ProgressBar napredak;
    LinearLayout traka;
    ValueCallback<Uri[]> cekaFajl;
    View punEkran;
    WebChromeClient.CustomViewCallback punEkranKraj;
    volatile boolean tamno, reklame = true;
    final Set<String> listaReklama = new HashSet<>();
    JSONArray istorija;
    volatile boolean traziRadi = false;   // Traži i pročitaj: ekran ostaje upaljen dok program čita sajtove
    final Handler rucka = new Handler(Looper.getMainLooper());

    static class Kartica {
        WebView web;
        boolean privatna;   // ne pamti se u istoriji ni među karticama
        volatile String url = "";
        String naslov = "";
        boolean latinica;   // prevod na srpski: Google daje ćirilicu, pa je pretvaramo u latinicu
        String zaAnalizu;   // tekst strane (JSON) koji čeka da ga predamo strani za analizu
    }

    @Override
    protected void onCreate(Bundle sacuvano) {
        super.onCreate(sacuvano);
        getWindow().setStatusBarColor(PLAVA);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        LinearLayout koren = new LinearLayout(this);
        koren.setOrientation(LinearLayout.VERTICAL);
        koren.setBackgroundColor(Color.WHITE);

        traka = new LinearLayout(this);
        traka.setOrientation(LinearLayout.HORIZONTAL);
        traka.setGravity(Gravity.CENTER_VERTICAL);
        traka.setBackgroundColor(PLAVA);
        traka.setPadding(dp(6), dp(6), dp(6), dp(6));

        TextView nazad = dugme("‹", 26);
        nazad.setOnClickListener(v -> { if (aktivna != null && aktivna.web.canGoBack()) aktivna.web.goBack(); });
        traka.addView(nazad, new LinearLayout.LayoutParams(dp(40), dp(44)));

        TextView kuca = dugme("⌂", 22);
        kuca.setOnClickListener(v -> otvori(POCETNA));
        traka.addView(kuca, new LinearLayout.LayoutParams(dp(40), dp(44)));

        adresa = new EditText(this);
        adresa.setSingleLine(true);
        adresa.setHint("Pretraži ili upiši adresu");
        adresa.setHintTextColor(Color.parseColor("#8a94a6"));
        adresa.setTextColor(Color.parseColor("#16202b"));
        adresa.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        adresa.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        adresa.setImeOptions(EditorInfo.IME_ACTION_GO);
        adresa.setSelectAllOnFocus(true);
        adresa.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable pozadina = new GradientDrawable();
        pozadina.setColor(Color.WHITE);
        pozadina.setCornerRadius(dp(22));
        adresa.setBackground(pozadina);
        adresa.setOnEditorActionListener((v, id, e) -> {
            boolean enter = e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN;
            if (id == EditorInfo.IME_ACTION_GO || enter) {
                otvori(uAdresu(adresa.getText().toString()));
                sakrijTastaturu();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams lpA = new LinearLayout.LayoutParams(0, dp(44), 1f);
        lpA.setMargins(dp(4), 0, dp(4), 0);
        traka.addView(adresa, lpA);

        dugmeKartice = dugme("1", 15);
        GradientDrawable okvir = new GradientDrawable();
        okvir.setStroke(dp(2), Color.WHITE);
        okvir.setCornerRadius(dp(6));
        dugmeKartice.setBackground(okvir);
        dugmeKartice.setOnClickListener(v -> prikaziKartice());
        LinearLayout.LayoutParams lpK = new LinearLayout.LayoutParams(dp(32), dp(32));
        lpK.setMargins(dp(4), 0, dp(6), 0);
        traka.addView(dugmeKartice, lpK);

        TextView meni = dugme("⋮", 24);
        meni.setOnClickListener(this::prikaziMeni);
        traka.addView(meni, new LinearLayout.LayoutParams(dp(36), dp(44)));

        koren.addView(traka, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        napredak = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        napredak.setMax(100);
        napredak.setVisibility(View.GONE);
        koren.addView(napredak, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        sadrzaj = new FrameLayout(this);
        koren.addView(sadrzaj, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(koren);
        CookieManager.getInstance().setAcceptCookie(true);
        SharedPreferences pod = getSharedPreferences("pregledac", MODE_PRIVATE);
        tamno = pod.getBoolean("tamno", false);
        reklame = pod.getBoolean("reklame", true);
        for (String r : asset("reklame.txt").split("\n")) { String t = r.trim().toLowerCase(); if (!t.isEmpty() && !t.startsWith("#")) listaReklama.add(t); }

        String spoljna = adresaIzNamere(getIntent());
        if (!vratiKartice()) novaKartica(spoljna != null ? spoljna : POCETNA);
        else if (spoljna != null) novaKartica(spoljna);
        proveriAzuriranje(false);
    }

    // ---------- kartice ----------

    void otvori(String url) {
        if (aktivna == null) { novaKartica(url); return; }
        aktivna.web.loadUrl(url);
    }

    Kartica novaKartica(String url) { return novaKartica(url, false); }

    Kartica novaKartica(String url, boolean privatna) {
        Kartica k = new Kartica();
        k.privatna = privatna;
        k.web = napraviWeb(k);
        kartice.add(k);
        izaberi(k);
        k.web.loadUrl(url);
        return k;
    }

    void izaberi(Kartica k) {
        aktivna = k;
        sadrzaj.removeAllViews();
        if (k.web.getParent() instanceof ViewGroup) ((ViewGroup) k.web.getParent()).removeView(k.web);
        sadrzaj.addView(k.web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        osveziTraku();
    }

    void zatvori(Kartica k) {
        int i = kartice.indexOf(k);
        if (i < 0) return;
        kartice.remove(i);
        sadrzaj.removeView(k.web);
        if (k.privatna) { k.web.clearHistory(); k.web.clearFormData(); }
        k.web.destroy();
        if (kartice.isEmpty()) { novaKartica(POCETNA); return; }
        if (k == aktivna) izaberi(kartice.get(Math.max(0, i - 1)));
        else osveziTraku();
    }

    void prikaziKartice() {
        List<String> stavke = new ArrayList<>();
        for (Kartica k : kartice) {
            String t = k.naslov == null || k.naslov.isEmpty() ? k.url : k.naslov;
            stavke.add((k == aktivna ? "● " : "") + (k.privatna ? "🕶 " : "") + (t.length() > 60 ? t.substring(0, 60) + "…" : t));
        }
        stavke.add("＋ Nova kartica");
        stavke.add("🕶 Nova privatna kartica");
        new AlertDialog.Builder(this)
            .setTitle("Kartice (" + kartice.size() + ")")
            .setItems(stavke.toArray(new String[0]), (d, i) -> {
                if (i == kartice.size()) novaKartica(POCETNA);
                else if (i == kartice.size() + 1) novaKartica(POCETNA, true);
                else izaberi(kartice.get(i));
            })
            .setNeutralButton("Zatvori ovu", (d, w) -> { if (aktivna != null) zatvori(aktivna); })
            .setNegativeButton("Zatvori sve", (d, w) -> {
                for (Kartica k : new ArrayList<>(kartice)) { sadrzaj.removeView(k.web); k.web.destroy(); }
                kartice.clear();
                novaKartica(POCETNA);
            })
            .show();
    }

    void prikaziMeni(View v) {
        PopupMenu pm = new PopupMenu(this, v);
        String[][] stavke = {
            { "9", "🔍 Analiziraj ovu stranu" }, { "10", "☆ Dodaj u omiljene" }, { "11", "⭐ Omiljeni sajtovi" }, { "19", "📁 Sačuvani projekti" }, { "12", "📲 Pošalji na računar" },
            { "13", "🕘 Istorija" }, { "1", "Nova kartica" }, { "14", "🕶 Nova privatna kartica" }, { "15", "📖 Režim čitanja" },
            { "8", jePrevod(aktivna == null ? "" : aktivna.url) ? "Prevod: jezik ili original" : "🌐 Prevedi stranu" },
            { "4", "Napravi izveštaj za ovu stranu" }, { "5", "Sačuvaj kao PDF" }, { "6", "Podeli link" }, { "7", "Otvori u drugom pregledaču" },
            { "2", "Osveži" }, { "3", "Napred" }, { "16", "🌙 Tamni režim za sve sajtove" }, { "17", "🛡 Blokiraj reklame" }, { "18", "⬆ Proveri novu verziju" } };
        for (int i = 0; i < stavke.length; i++) pm.getMenu().add(0, Integer.parseInt(stavke[i][0]), i, stavke[i][1]);
        pm.getMenu().findItem(16).setCheckable(true).setChecked(tamno);
        pm.getMenu().findItem(17).setCheckable(true).setChecked(reklame);
        pm.setOnMenuItemClickListener(item -> {
            if (aktivna == null) return true;
            WebView w = aktivna.web;
            switch (item.getItemId()) {
                case 1: novaKartica(POCETNA); break;
                case 2: w.reload(); break;
                case 3: if (w.canGoForward()) w.goForward(); break;
                case 4: {
                    String tema = aktivna.naslov == null || aktivna.naslov.isEmpty() ? aktivna.url : aktivna.naslov;
                    String izv = POCETNA + "/?izvestaj=1&ideja=" + kodiraj(tema);
                    String o = original(aktivna.url);
                    if (o.startsWith("http") && !o.startsWith(POCETNA)) izv += "&linkovi=" + kodiraj(o);
                    novaKartica(izv);
                    break;
                }
                case 5: stampajStranu(w, aktivna.naslov); break;
                case 6: {
                    Intent s = new Intent(Intent.ACTION_SEND);
                    s.setType("text/plain");
                    s.putExtra(Intent.EXTRA_TEXT, aktivna.url);
                    startActivity(Intent.createChooser(s, "Podeli link"));
                    break;
                }
                case 7: spolja(aktivna.url); break;
                case 8: prevedi(aktivna); break;
                case 9: analiziraj(aktivna); break;
                case 10: omiljeni(aktivna, "dodaj"); break;
                case 11: novaKartica(POCETNA + "/omiljeni.html"); break;
                case 12: omiljeni(aktivna, "posalji"); break;
                case 13: prikaziIstoriju(""); break;
                case 14: novaKartica(POCETNA, true); break;
                case 15: citanje(w); break;
                case 16: tamno = !tamno; podesi("tamno", tamno); for (Kartica x : kartice) primeniTamno(x.web); break;
                case 17: reklame = !reklame; podesi("reklame", reklame); w.reload(); poruka(reklame ? "Reklame se blokiraju." : "Reklame više nisu blokirane."); break;
                case 18: proveriAzuriranje(true); break;
                case 19: novaKartica(POCETNA + "/projekti.html"); break;
            }
            return true;
        });
        pm.show();
    }

    void osveziTraku() {
        dugmeKartice.setText(String.valueOf(kartice.size()));
        if (aktivna != null && !adresa.hasFocus()) adresa.setText(prikaz(aktivna.url));
    }

    // ---------- web prikaz ----------

    WebView napraviWeb(Kartica k) {
        WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
        w.addJavascriptInterface(new Most(k), "ScoutviaAndroid");
        if (k.privatna) { s.setCacheMode(WebSettings.LOAD_NO_CACHE); s.setSaveFormData(false); }

        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String u = req.getUrl().toString();
                String sema = req.getUrl().getScheme();
                if ("http".equals(sema) || "https".equals(sema)) return false;
                if ("intent".equals(sema)) {
                    try {
                        Intent i = Intent.parseUri(u, Intent.URI_INTENT_SCHEME);
                        String rezerva = i.getStringExtra("browser_fallback_url");
                        if (rezerva != null && (rezerva.startsWith("https://") || rezerva.startsWith("http://"))) { view.loadUrl(rezerva); return true; }
                        i.addCategory(Intent.CATEGORY_BROWSABLE);
                        i.setComponent(null);
                        i.setSelector(null);
                        startActivity(i);
                    } catch (Exception e) { poruka("Ovaj link ne može da se otvori."); }
                    return true;
                }
                spolja(u); // mailto:, tel:, market: i sl. idu u odgovarajuću aplikaciju
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (reklame && !req.isForMainFrame() && jeReklama(req.getUrl().getHost()))
                    return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                return null;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap ikona) {
                if (!traziRadi) getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);   // nova strana: ne drži ekran više
                k.url = url;
                if (k == aktivna) { osveziTraku(); napredak.setVisibility(View.VISIBLE); }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                k.url = url;
                if (k.zaAnalizu != null && url.startsWith(POCETNA + "/analiza.html")) {
                    view.evaluateJavascript("window.__scoutviaTekst=" + k.zaAnalizu + ";window.dispatchEvent(new Event('scoutvia-tekst'))", null);
                    k.zaAnalizu = null;
                }
                if (k.latinica && jePrevod(url)) view.evaluateJavascript(latinicaJs(), null);
                else if (!jePrevod(url)) k.latinica = false;
                k.naslov = view.getTitle();
                primeniTamno(view);
                if (!k.privatna) upisiIstoriju(url, k.naslov);
                if (k == aktivna) { osveziTraku(); napredak.setVisibility(View.GONE); }
                sacuvajKartice();
            }
        });

        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                if (k == aktivna) { napredak.setProgress(p); napredak.setVisibility(p < 100 ? View.VISIBLE : View.GONE); }
            }

            @Override
            public void onReceivedTitle(WebView view, String naslov) { k.naslov = naslov; }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> povratak, FileChooserParams p) {
                if (cekaFajl != null) cekaFajl.onReceiveValue(null);
                cekaFajl = povratak;
                try {
                    startActivityForResult(p.createIntent(), IZBOR_FAJLA);
                } catch (ActivityNotFoundException e) {
                    cekaFajl = null;
                    poruka("Nema aplikacije za izbor fajla.");
                    return false;
                }
                return true;
            }

            @Override
            public void onShowCustomView(View pogled, CustomViewCallback kraj) {
                if (punEkran != null) { kraj.onCustomViewHidden(); return; }
                punEkran = pogled;
                punEkranKraj = kraj;
                traka.setVisibility(View.GONE);
                sadrzaj.addView(pogled, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override
            public void onHideCustomView() { izadjiIzPunogEkrana(); }
        });

        w.setDownloadListener((url, korisnik, opis, mime, duzina) -> {
            if (!url.startsWith("http")) { poruka("Ovo preuzimanje nije podržano."); return; }
            try {
                String ime = URLUtil.guessFileName(url, opis, mime);
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                r.setMimeType(mime);
                String kolacic = CookieManager.getInstance().getCookie(url);
                if (kolacic != null) r.addRequestHeader("Cookie", kolacic);
                r.addRequestHeader("User-Agent", korisnik);
                r.setTitle(ime);
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, ime);
                ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
                poruka("Preuzimam: " + ime);
            } catch (Exception e) {
                spolja(url);
            }
        });
        return w;
    }

    void izadjiIzPunogEkrana() {
        if (punEkran == null) return;
        sadrzaj.removeView(punEkran);
        punEkran = null;
        traka.setVisibility(View.VISIBLE);
        if (punEkranKraj != null) punEkranKraj.onCustomViewHidden();
        punEkranKraj = null;
    }

    @Override
    protected void onActivityResult(int zahtev, int rezultat, Intent podaci) {
        super.onActivityResult(zahtev, rezultat, podaci);
        if (zahtev == IZBOR_FAJLA && cekaFajl != null) {
            cekaFajl.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(rezultat, podaci));
            cekaFajl = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (punEkran != null) { izadjiIzPunogEkrana(); return; }
        if (aktivna != null && aktivna.web.canGoBack()) { aktivna.web.goBack(); return; }
        if (kartice.size() > 1 && aktivna != null) { zatvori(aktivna); return; }
        super.onBackPressed();
    }

    @Override
    protected void onNewIntent(Intent namera) {
        super.onNewIntent(namera);
        String u = adresaIzNamere(namera);
        if (u != null) novaKartica(u);
    }

    @Override
    protected void onPause() {
        super.onPause();
        sacuvajKartice();
        CookieManager.getInstance().flush();
    }

    // ---------- prevod strane (Google prevodilac) ----------
    static boolean jePrevod(String url) {
        try { String h = Uri.parse(url).getHost(); return h != null && h.endsWith(".translate.goog"); } catch (Exception e) { return false; }
    }

    // https://www-primer-com.translate.goog/put?_x_tr_sl=auto... -> https://www.primer.com/put
    static String original(String url) {
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost();
            if (h == null || !h.endsWith(".translate.goog")) return url;
            String ime = h.substring(0, h.length() - ".translate.goog".length()).replace("--", "~~").replace("-", ".").replace("~~", "-");
            Uri.Builder b = u.buildUpon().authority(ime).clearQuery();
            for (String q : u.getQueryParameterNames()) if (!q.startsWith("_x_tr_")) for (String v : u.getQueryParameters(q)) b.appendQueryParameter(q, v);
            return b.build().toString();
        } catch (Exception e) { return url; }
    }

    void prevedi(Kartica k) {
        final String[] imena = jePrevod(k.url)
            ? new String[] { "Srpski (latinica)", "Srpski (ćirilica)", "Engleski", "Nemački", "Prikaži original" }
            : new String[] { "Srpski (latinica)", "Srpski (ćirilica)", "Engleski", "Nemački" };
        final String[] jezici = { "sr", "sr", "en", "de" };
        new AlertDialog.Builder(this).setTitle("Prevedi stranu na…").setItems(imena, (d, i) -> {
            String izvor = original(k.url);
            if (i == 4) { k.latinica = false; k.web.loadUrl(izvor); return; }
            if (!izvor.startsWith("http")) { poruka("Ova strana ne može da se prevede."); return; }
            k.latinica = i == 0;
            k.web.loadUrl("https://translate.google.com/translate?sl=auto&tl=" + jezici[i] + "&hl=sr&u=" + kodiraj(izvor));
        }).show();
    }

    // Analiziraj ovu stranu: tekst strane ide Scoutvia AI-ju, analiza se otvara u novoj kartici
    void analiziraj(Kartica k) {
        final String izvor = original(k.url);
        if (!izvor.startsWith("http") || izvor.startsWith(POCETNA)) { poruka("Otvori neki sajt (npr. konkurenta), pa izaberi Analiziraj."); return; }
        k.web.evaluateJavascript("(document.title+'\\n'+(document.body?document.body.innerText:'')).slice(0,20000)", v -> {
            Kartica n = novaKartica(POCETNA + "/analiza.html?t=1&url=" + kodiraj(izvor));
            n.zaAnalizu = (v == null || !v.startsWith("\"")) ? "''" : v;   // v je već JSON tekst
        });
    }

    // ---------- omiljeni, slanje na računar, istorija, čitanje, tamni režim, reklame, nova verzija ----------
    String asset(String ime) {
        try (java.io.InputStream in = getAssets().open(ime)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    void podesi(String kljuc, boolean v) { getSharedPreferences("pregledac", MODE_PRIVATE).edit().putBoolean(kljuc, v).apply(); }

    boolean jeReklama(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        while (h.contains(".")) {
            if (listaReklama.contains(h)) return true;
            h = h.substring(h.indexOf('.') + 1);
        }
        return false;
    }

    void omiljeni(Kartica k, String radnja) {
        String u = original(k.url);
        if (!u.startsWith("http") || u.startsWith(POCETNA)) {
            if ("dodaj".equals(radnja)) novaKartica(POCETNA + "/omiljeni.html"); else poruka("Otvori neki sajt, pa ga pošalji.");
            return;
        }
        String naslov = k.naslov == null ? "" : k.naslov;
        novaKartica(POCETNA + "/omiljeni.html?" + radnja + "=" + kodiraj(u) + "&naslov=" + kodiraj(naslov) + ("posalji".equals(radnja) ? "&od=telefon" : ""));
    }

    String tamnoCss;
    void primeniTamno(WebView w) {
        if (tamnoCss == null) tamnoCss = JSONObject.quote(asset("tamno.css"));
        String u = w.getUrl();
        if (tamno && u != null && u.startsWith("http"))
            w.evaluateJavascript("(function(){var s=document.getElementById('sv-tamno');if(!s){s=document.createElement('style');s.id='sv-tamno';(document.head||document.documentElement).appendChild(s);}s.textContent=" + tamnoCss + ";})()", null);
        else w.evaluateJavascript("(function(){var s=document.getElementById('sv-tamno');if(s)s.remove();})()", null);
    }

    void citanje(WebView w) {
        String js = asset("citanje.js");
        if (js.isEmpty()) return;
        w.evaluateJavascript(js, v -> { if ("\"malo\"".equals(v)) poruka("Na ovoj strani nema dovoljno teksta za režim čitanja. Najbolje radi na člancima i vestima."); });
    }

    JSONArray istorija() {
        if (istorija == null) {
            try { istorija = new JSONArray(getSharedPreferences("pregledac", MODE_PRIVATE).getString("istorija", "[]")); }
            catch (Exception e) { istorija = new JSONArray(); }
        }
        return istorija;
    }

    void upisiIstoriju(String url, String naslov) {
        if (url == null || !url.startsWith("http")) return;
        try {
            JSONArray stara = istorija();
            if (stara.length() > 0 && url.equals(stara.getJSONObject(0).optString("u"))) {
                if (naslov != null && !naslov.isEmpty()) stara.getJSONObject(0).put("n", naslov);
            } else {
                JSONArray nova = new JSONArray();
                nova.put(new JSONObject().put("u", url).put("n", naslov == null ? "" : naslov).put("t", System.currentTimeMillis()));
                for (int i = 0; i < stara.length() && i < 999; i++) nova.put(stara.get(i));
                istorija = nova;
            }
            getSharedPreferences("pregledac", MODE_PRIVATE).edit().putString("istorija", istorija.toString()).apply();
        } catch (Exception ignored) { }
    }

    void prikaziIstoriju(String trazi) {
        final List<String> adrese = new ArrayList<>();
        final List<String> redovi = new ArrayList<>();
        String q = trazi == null ? "" : trazi.trim().toLowerCase();
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d.M. HH:mm", java.util.Locale.getDefault());
        JSONArray l = istorija();
        for (int i = 0; i < l.length() && redovi.size() < 200; i++) {
            JSONObject x = l.optJSONObject(i);
            if (x == null) continue;
            String u = x.optString("u"), n = x.optString("n");
            if (!q.isEmpty() && !(u + " " + n).toLowerCase().contains(q)) continue;
            String host = Uri.parse(u).getHost();
            String naslov = n.isEmpty() ? (host == null ? u : host) : n;
            if (naslov.length() > 70) naslov = naslov.substring(0, 70) + "…";
            adrese.add(u);
            redovi.add(naslov + "\n" + f.format(new java.util.Date(x.optLong("t"))) + " · " + (host == null ? "" : host.replaceFirst("^www\\.", "")));
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(q.isEmpty() ? "🕘 Istorija" : "🕘 Istorija: „" + trazi.trim() + "“");
        if (redovi.isEmpty()) b.setMessage(q.isEmpty() ? "Istorija je prazna. Privatne kartice se ne pamte." : "Nema rezultata.");
        else b.setItems(redovi.toArray(new String[0]), (d, i) -> otvori(adrese.get(i)));
        b.setNeutralButton("Pretraži", (d, w) -> {
            EditText polje = new EditText(this);
            polje.setSingleLine(true);
            polje.setHint("npr. pekara ili ime sajta");
            new AlertDialog.Builder(this).setTitle("Pretraži istoriju").setView(polje)
                .setPositiveButton("Traži", (d2, w2) -> prikaziIstoriju(polje.getText().toString()))
                .setNegativeButton("Otkaži", null).show();
        });
        b.setNegativeButton("Obriši sve", (d, w) -> new AlertDialog.Builder(this).setMessage("Obrisati celu istoriju sa telefona?")
            .setPositiveButton("Obriši", (d2, w2) -> {
                istorija = new JSONArray();
                getSharedPreferences("pregledac", MODE_PRIVATE).edit().putString("istorija", "[]").apply();
                poruka("Istorija je obrisana.");
            }).setNegativeButton("Ne", null).show());
        b.setPositiveButton("Zatvori", null);
        b.show();
    }

    // Nova verzija: proverava GitHub (Releases) najviše jednom dnevno, ili odmah iz menija
    static final String REPO = "maricevicnikola769-cell/scoutvia-pregledac";
    static boolean novija(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int p = i < x.length ? broj(x[i]) : 0, q = i < y.length ? broj(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }
    static int broj(String s) { try { return Integer.parseInt(s.replaceAll("\\D", "")); } catch (Exception e) { return 0; } }

    void proveriAzuriranje(boolean rucno) {
        SharedPreferences sp = getSharedPreferences("pregledac", MODE_PRIVATE);
        long sad = System.currentTimeMillis();
        if (!rucno && sad - sp.getLong("provera", 0) < 24L * 3600 * 1000) return;
        sp.edit().putLong("provera", sad).apply();
        if (rucno) poruka("Proveravam…");
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + REPO + "/releases/latest").openConnection();
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setConnectTimeout(10000); c.setReadTimeout(10000);
                if (c.getResponseCode() != 200) throw new Exception("GitHub " + c.getResponseCode());
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = c.getInputStream()) { byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n); }
                JSONObject d = new JSONObject(b.toString("UTF-8"));
                String tag = d.optString("tag_name"), v = tag.replaceFirst("^.*?v(?=\\d)", "");
                String apk = null;
                JSONArray as = d.optJSONArray("assets");
                for (int i = 0; as != null && i < as.length(); i++) if (as.getJSONObject(i).optString("name").endsWith(".apk")) apk = as.getJSONObject(i).optString("browser_download_url");
                String moja = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                final String link = apk, verzija = v;
                if (link == null || !novija(v, moja == null ? "0" : moja)) { if (rucno) poruka("Imaš najnoviju verziju (" + moja + ")."); return; }
                runOnUiThread(() -> new AlertDialog.Builder(this).setTitle("Nova verzija " + verzija)
                    .setMessage("Stigla je nova verzija Scoutvia Pregledača. Preuzmi je, pa dodirni obaveštenje o preuzimanju da je instaliraš.")
                    .setPositiveButton("Preuzmi", (d1, w1) -> preuzmiApk(link, verzija))
                    .setNegativeButton("Kasnije", null).show());
            } catch (Exception e) { if (rucno) poruka("Provera nije uspela: " + e.getMessage()); }
        }).start();
    }

    void preuzmiApk(String link, String verzija) {
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(link));
            r.setMimeType("application/vnd.android.package-archive");
            r.setTitle("Scoutvia Pregledač " + verzija);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "scoutvia-pregledac-" + cistoIme(verzija) + ".apk");
            ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
            poruka("Preuzimam novu verziju. Kad se završi, dodirni obaveštenje da je instaliraš.");
        } catch (Exception e) { spolja(link); }
    }

    String latinicaCache;
    String latinicaJs() {
        if (latinicaCache == null) {
            try (java.io.InputStream in = getAssets().open("latinica.js")) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096]; int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                latinicaCache = b.toString("UTF-8");
            } catch (Exception e) { latinicaCache = ""; }
        }
        return latinicaCache;
    }

    // ---------- pomoćne ----------

    String adresaIzNamere(Intent n) {
        if (n == null) return null;
        if (Intent.ACTION_VIEW.equals(n.getAction()) && n.getData() != null) {
            String s = n.getData().getScheme();
            if ("http".equals(s) || "https".equals(s)) return n.getData().toString();
        }
        if (Intent.ACTION_WEB_SEARCH.equals(n.getAction())) {
            String q = n.getStringExtra("query");
            if (q != null && !q.trim().isEmpty()) return uAdresu(q);
        }
        return null;
    }

    // Tekst iz adresne trake: adresa sajta ili pretraga na Scoutvia sajtu
    static String uAdresu(String tekst) {
        String t = tekst == null ? "" : tekst.trim();
        if (t.isEmpty()) return POCETNA;
        if (t.startsWith("http://") || t.startsWith("https://")) return t;
        if (!t.contains(" ") && t.contains(".") && !t.endsWith(".") && t.length() < 200) return "https://" + t;
        return POCETNA + "/?tab=2&q=" + kodiraj(t);
    }

    static String prikaz(String url) {
        if (url == null) return "";
        if (url.startsWith(POCETNA + "/?tab=2&q=")) {
            try { return java.net.URLDecoder.decode(url.substring((POCETNA + "/?tab=2&q=").length()), "UTF-8"); } catch (Exception e) { return url; }
        }
        return url.replaceFirst("^https://", "");
    }

    static String kodiraj(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (Exception e) { return ""; }
    }

    void sacuvajKartice() {
        try {
            JSONArray a = new JSONArray();
            for (Kartica k : kartice) if (!k.privatna && k.url != null && k.url.startsWith("http")) a.put(k.url);
            getSharedPreferences("pregledac", MODE_PRIVATE).edit()
                .putString("kartice", a.toString())
                .putInt("aktivna", Math.max(0, Math.min(a.length() - 1, kartice.indexOf(aktivna))))
                .apply();
        } catch (Exception ignored) { }
    }

    boolean vratiKartice() {
        try {
            SharedPreferences sp = getSharedPreferences("pregledac", MODE_PRIVATE);
            JSONArray a = new JSONArray(sp.getString("kartice", "[]"));
            if (a.length() == 0) return false;
            for (int i = 0; i < a.length() && i < 20; i++) {
                Kartica k = new Kartica();
                k.web = napraviWeb(k);
                k.url = a.getString(i);
                kartice.add(k);
                k.web.loadUrl(k.url);
            }
            izaberi(kartice.get(Math.min(sp.getInt("aktivna", 0), kartice.size() - 1)));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    void spolja(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            startActivity(Intent.createChooser(i, "Otvori pomoću"));
        } catch (Exception e) {
            poruka("Nema aplikacije za ovaj link.");
        }
    }

    void stampajStranu(WebView w, String ime) {
        PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        String naziv = cistoIme(ime);
        pm.print(naziv, w.createPrintDocumentAdapter(naziv),
                new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
    }

    void sakrijTastaturu() {
        adresa.clearFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(adresa.getWindowToken(), 0);
        osveziTraku();
    }

    TextView dugme(String tekst, int velicina) {
        TextView b = new TextView(this);
        b.setText(tekst);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, velicina);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) b.setForeground(getDrawable(tv.resourceId));
        return b;
    }

    int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    static String cistoIme(String ime) {
        String s = ime == null ? "" : ime.replaceAll("[^\\w.\\- ]", "_").trim();
        if (s.isEmpty()) s = "scoutvia";
        return s.length() > 90 ? s.substring(0, 90) : s;
    }

    void poruka(String tekst) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, tekst, Toast.LENGTH_LONG).show());
    }

    // ---------- Traži i pročitaj: Google pretraga u novoj kartici, pa sajtovi jedan po jedan; tekst se vraća Scoutvia projektu ----------
    static final String IZVUCI_REZULTATE = "(function(){var iz=function(h){try{var u=new URL(h,location.href);if(/(^|\\.)google\\./.test(u.hostname)&&u.pathname==='/url')return u.searchParams.get('q')||u.searchParams.get('url')||'';return u.href;}catch(e){return '';}};"
        + "var los=function(h){return /(^|\\.)(google|youtube|gstatic|googleusercontent|googleadservices|doubleclick|blogger|schema)\\./.test(h)||/^(accounts|support|policies|maps)\\./.test(h);};"
        + "var vid={},out=[];var koren=document.querySelector('#rso')||document.querySelector('#search')||document.querySelector('#center_col')||document.querySelector('#main')||document.body;"
        + "var l=[].slice.call(koren.querySelectorAll('a[href] h3, a[href] [role=heading]')).map(function(h){return h.closest('a');}).concat([].slice.call(koren.querySelectorAll('a[href]')));"
        + "for(var i=0;i<l.length&&out.length<10;i++){var a=l[i];if(!a)continue;var url=iz(a.getAttribute('href')||'');if(!/^https?:/.test(url))continue;var host='';try{host=new URL(url).hostname;}catch(e){continue;}"
        + "if(los(host)||vid[host])continue;var h=a.querySelector('h3, [role=heading]');var nas=((h&&h.innerText)||a.innerText||'').trim().split('\\n')[0];if(nas.length<6)continue;vid[host]=1;out.push({url:url,naslov:nas.slice(0,200)});}"
        + "return out;})()";
    static final String STANJE_GOOGLE = "(function(){var t=document.body?document.body.innerText.slice(0,3000):'';return (document.querySelector('#captcha-form, iframe[src*=\"recaptcha\"], form[action*=\"sorry\"]')||/unusual traffic|neuobičajen|nisam robot|not a robot/i.test(t))?'robot':(document.querySelector('form[action*=\"consent\"], #L2AGLb')?'kolacici':'ok');})()";
    static final String CITAJ_STRANU = "(document.title+'\\n'+(document.body?document.body.innerText:'')).replace(/\\n{3,}/g,'\\n\\n').slice(0,6000)";

    static String izJsString(String v) {   // evaluateJavascript vraća JSON; string pretvaramo nazad u tekst
        try { return new JSONArray("[" + v + "]").optString(0, ""); } catch (Exception e) { return ""; }
    }

    void traziIProcitaj(Kartica izvor, String cb, String upit, int n, String jezik, boolean zatvori) {
        if (traziRadi) { vratiPretragu(izvor, cb, "{\"ok\":false,\"greska\":\"Već tražim nešto drugo. Sačekaj da završi.\"}"); return; }
        traziRadi = true;
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String jz = jezik != null && jezik.matches("sr|en|de|nl|fr|it|es|ru|hu|ro") ? jezik : "sr";
        Kartica g = novaKartica("https://www.google.com/search?hl=" + jz + ("sr".equals(jz) ? "" : "&lr=lang_" + jz) + "&num=10&q=" + kodiraj(upit), izvor.privatna);
        List<Kartica> otvorene = new ArrayList<>();
        otvorene.add(g);
        cekajRezultate(izvor, cb, g, Math.max(1, Math.min(8, n)), zatvori, otvorene, 0);
    }

    void cekajRezultate(Kartica izvor, String cb, Kartica g, int n, boolean zatvori, List<Kartica> otvorene, int pokusaj) {
        rucka.postDelayed(() -> {
            if (!kartice.contains(g)) { zavrsiPretragu(izvor, cb, "{\"ok\":false,\"greska\":\"Kartica sa pretragom je zatvorena.\"}", otvorene, false); return; }
            if (g.web.getProgress() < 100 && pokusaj < 180) { cekajRezultate(izvor, cb, g, n, zatvori, otvorene, pokusaj + 1); return; }
            String u = g.url == null ? "" : g.url;
            if (u.matches(".*(/sorry/|consent\\.|captcha).*") && pokusaj < 180) { cekajRezultate(izvor, cb, g, n, zatvori, otvorene, pokusaj + 1); return; }
            g.web.evaluateJavascript(STANJE_GOOGLE, st -> {
                String stanje = izJsString(st);
                if (!"ok".equals(stanje) && pokusaj < 180) { cekajRezultate(izvor, cb, g, n, zatvori, otvorene, pokusaj + 1); return; }   // korisnik rešava „Nisam robot“ ili kolačiće
                g.web.evaluateJavascript(IZVUCI_REZULTATE, v -> {
                    JSONArray rez;
                    try { rez = new JSONArray(v == null || "null".equals(v) ? "[]" : v); } catch (Exception e) { rez = new JSONArray(); }
                    if (rez.length() == 0) {
                        if (pokusaj < 25) { cekajRezultate(izvor, cb, g, n, zatvori, otvorene, pokusaj + 1); return; }
                        zavrsiPretragu(izvor, cb, "{\"ok\":false,\"greska\":\"Na Google strani nisam našao rezultate (" + String.valueOf(g.naslov).replace("\"", "'") + ").\"}", otvorene, zatvori);
                        return;
                    }
                    citajRedom(izvor, cb, rez, 0, Math.min(n, rez.length()), new JSONArray(), zatvori, otvorene);
                });
            });
        }, 1000);
    }

    // Sajtovi se otvaraju jedan po jedan u novoj kartici (telefon je sporiji od računara), tekst se čita kad se strana učita
    void citajRedom(Kartica izvor, String cb, JSONArray rez, int i, int n, JSONArray strane, boolean zatvori, List<Kartica> otvorene) {
        if (i >= n) {
            try { JSONObject o = new JSONObject(); o.put("ok", true); o.put("strane", strane); zavrsiPretragu(izvor, cb, o.toString(), otvorene, zatvori); }
            catch (Exception e) { zavrsiPretragu(izvor, cb, "{\"ok\":false,\"greska\":\"Greška pri slanju.\"}", otvorene, zatvori); }
            return;
        }
        JSONObject r = rez.optJSONObject(i);
        String url = r == null ? "" : r.optString("url", "");
        if (url.isEmpty()) { citajRedom(izvor, cb, rez, i + 1, n, strane, zatvori, otvorene); return; }
        Kartica s = novaKartica(url, izvor.privatna);
        otvorene.add(s);
        cekajStranu(izvor, cb, rez, i, n, strane, zatvori, otvorene, s, r.optString("naslov", ""), 0);
    }

    void cekajStranu(Kartica izvor, String cb, JSONArray rez, int i, int n, JSONArray strane, boolean zatvori, List<Kartica> otvorene, Kartica s, String naslov, int pokusaj) {
        rucka.postDelayed(() -> {
            if (!kartice.contains(s)) { citajRedom(izvor, cb, rez, i + 1, n, strane, zatvori, otvorene); return; }
            if (s.web.getProgress() < 100 && pokusaj < 30) { cekajStranu(izvor, cb, rez, i, n, strane, zatvori, otvorene, s, naslov, pokusaj + 1); return; }   // do 15 s
            rucka.postDelayed(() -> s.web.evaluateJavascript(CITAJ_STRANU, v -> {
                String tekst = izJsString(v);
                if (tekst.length() > 80) {
                    try { JSONObject o = new JSONObject(); o.put("url", s.url == null || s.url.isEmpty() ? rez.optJSONObject(i).optString("url") : s.url);
                        o.put("naslov", naslov.isEmpty() ? s.web.getTitle() : naslov); o.put("tekst", tekst); strane.put(o); } catch (Exception e) { }
                }
                citajRedom(izvor, cb, rez, i + 1, n, strane, zatvori, otvorene);
            }), 1200);
        }, 500);
    }

    void zavrsiPretragu(Kartica izvor, String cb, String json, List<Kartica> otvorene, boolean zatvori) {
        traziRadi = false;
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (kartice.contains(izvor)) izaberi(izvor);
        if (zatvori) for (Kartica k : otvorene) if (kartice.contains(k) && k != izvor) zatvori(k);
        if (kartice.contains(izvor)) izaberi(izvor);
        vratiPretragu(izvor, cb, json);
    }

    void vratiPretragu(Kartica izvor, String cb, String json) {
        runOnUiThread(() -> {
            if (!kartice.contains(izvor)) return;
            izvor.web.evaluateJavascript("window.__scoutviaTrazi&&window.__scoutviaTrazi(" + JSONObject.quote(cb) + "," + json + ")", null);
        });
    }

    // Most za Scoutvia sajt: čuvanje izveštaja/logoa i PDF. Ostali sajtovi ga ne mogu koristiti.
    class Most {
        final Kartica k;
        Most(Kartica k) { this.k = k; }

        boolean dozvoljeno() {
            try { return SCOUTVIA_HOST.equals(Uri.parse(k.url).getHost()); } catch (Exception e) { return false; }
        }

        // Scoutvia javlja da AI radi (izveštaj, analiza): ekran ostaje upaljen dok ne stigne odgovor
        @JavascriptInterface
        public void ekran(boolean upaljen) {
            if (!dozvoljeno()) return;
            runOnUiThread(() -> {
                if (upaljen) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        @JavascriptInterface
        public void sacuvaj(String ime, String base64, String mime) {
            if (!dozvoljeno()) return;
            try {
                byte[] podaci = Base64.decode(base64, Base64.DEFAULT);
                if (podaci.length > 30 * 1024 * 1024) throw new Exception("fajl je prevelik");
                String fajl = cistoIme(ime);
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Downloads.DISPLAY_NAME, fajl);
                    cv.put(MediaStore.Downloads.MIME_TYPE, mime == null || mime.isEmpty() ? "application/octet-stream" : mime);
                    cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Scoutvia");
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri == null) throw new Exception("nema mesta za fajl");
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out == null) throw new Exception("fajl ne može da se otvori");
                        out.write(podaci);
                    }
                    poruka("Sačuvano u Preuzimanja/Scoutvia: " + fajl);
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir == null) throw new Exception("memorija nije dostupna");
                    dir.mkdirs();
                    File f = new File(dir, fajl);
                    try (FileOutputStream out = new FileOutputStream(f)) { out.write(podaci); }
                    poruka("Sačuvano: " + f.getAbsolutePath());
                }
            } catch (Exception e) {
                poruka("Fajl nije sačuvan: " + e.getMessage());
            }
        }

        // Traži i pročitaj (Scoutvia projekti): rezultat stiže preko window.__scoutviaTrazi(cb, json)
        @JavascriptInterface
        public void trazi(String cb, String upit, int n, String jezik, boolean zatvori) {
            if (!dozvoljeno() || upit == null || upit.trim().isEmpty()) return;
            String u = upit.trim().length() > 200 ? upit.trim().substring(0, 200) : upit.trim();
            runOnUiThread(() -> traziIProcitaj(k, cb, u, n, jezik, zatvori));
        }

        @JavascriptInterface
        public void stampaj(String ime) {
            if (!dozvoljeno()) return;
            runOnUiThread(() -> stampajStranu(k.web, ime));
        }
    }
}
