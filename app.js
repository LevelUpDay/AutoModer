(function () {
  var S = window.SITE, $ = function (id) { return document.getElementById(id); };
  var T = {
    en: { free: "Download for free", pay: "Pay ${a} and download", note0: "Same file at any price.", only: "One .jar file for Minecraft {mc}.",
      note1: "Payment opens in a new tab. The download starts right away.",
      bad: "Enter an amount from 0 to " + S.max + ".", done: "Download started. Next: install steps below." },
    uz: { free: "Tekin yuklab olish", pay: "${a} to'lab yuklab olish", note0: "Narxi qancha bo'lsa ham fayl bir xil.", only: "Minecraft {mc} uchun bitta .jar fayl.",
      note1: "To'lov yangi oynada ochiladi. Yuklanish darrov boshlanadi.",
      bad: "0 dan " + S.max + " gacha summa yozing.", done: "Yuklanish boshlandi. Keyingisi: pastdagi o'rnatish qadamlari." }
  };
  var lang = "en";

  function amount() {
    var t = $("amount").value.trim().replace(",", ".");
    if (t === "") return 0;
    var v = /^\d+(\.\d{1,2})?$/.test(t) ? Number(t) : NaN;
    return v >= 0 && v <= S.max ? v : NaN;
  }
  function money(v) { return "$" + (v % 1 ? v.toFixed(2) : v); }
  function paint() {
    var v = amount(), t = T[lang], bad = isNaN(v), paid = v > 0 && S.payUrl;
    $("go").disabled = bad;
    $("go").textContent = paid ? t.pay.replace("${a}", money(v)) : t.free;
    $("note").textContent = bad ? t.bad : paid ? t.note1 : S.payUrl ? t.note0 : t.only.replace("{mc}", $("mc").value);
    $("amount").setAttribute("aria-invalid", bad);
    if (!bad) $("slide").value = Math.min(20, v);
    $("slide").style.setProperty("--p", $("slide").value / 20 * 100 + "%");
    document.querySelectorAll("[data-v]").forEach(function (b) { b.setAttribute("aria-pressed", Number(b.dataset.v) === v); });
  }
  function setLang(l, save) {
    lang = T[l] ? l : "en";
    document.documentElement.lang = lang;
    document.documentElement.dataset.lang = lang;
    document.querySelectorAll("[data-set]").forEach(function (b) { b.setAttribute("aria-pressed", b.dataset.set === lang); });
    if (save) try { localStorage.setItem("lang", lang); } catch (e) { /* saqlash o'chiq */ }
    paint();
  }
  function ad(id, code) {
    if (!code) return;
    // createContextualFragment ichidagi <script> ham ishlaydi (innerHTML'da ishlamaydi)
    $(id).appendChild(document.createRange().createContextualFragment(code));
    $(id).hidden = false;
  }

  S.versions.forEach(function (v) { $("mc").add(new Option(v, v, v === S.main, v === S.main)); });
  $("mc").addEventListener("change", paint);
  $("price").hidden = !S.payUrl;
  $("amount").value = S.payUrl ? S.price : 0;
  $("amount").addEventListener("input", paint);
  $("slide").addEventListener("input", function () { $("amount").value = this.value; paint(); });
  document.querySelectorAll("[data-v]").forEach(function (b) {
    b.addEventListener("click", function () { $("amount").value = b.dataset.v; paint(); });
  });
  document.querySelectorAll("[data-set]").forEach(function (b) {
    b.addEventListener("click", function () { setLang(b.dataset.set, true); });
  });
  $("get").addEventListener("submit", function (e) {
    e.preventDefault();
    var v = amount();
    if (isNaN(v)) return;
    if (v > 0 && S.payUrl) window.open(S.payUrl.replace("{amount}", encodeURIComponent(v)), "_blank", "noopener");
    var a = document.createElement("a");
    a.href = S.file.replace("{mc}", $("mc").value).replace(/\+/g, "%2B");
    a.download = "";
    document.body.appendChild(a);
    a.click();
    a.remove();
    $("note").textContent = T[lang].done;
  });

  var saved = null;
  try { saved = localStorage.getItem("lang"); } catch (e) { /* saqlash o'chiq */ }
  setLang(saved || ((navigator.language || "").slice(0, 2) === "uz" ? "uz" : "en"));
  ad("ad-top", S.adTop);
  ad("ad-bottom", S.adBottom);
})();
