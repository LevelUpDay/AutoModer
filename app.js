(function () {
  var S = window.SITE, $ = function (id) { return document.getElementById(id); };
  var T = {
    en: { free: "Download for free", only: "One .jar file for Minecraft {mc}.", done: "Download started. Next: install steps below." },
    uz: { free: "Tekin yuklab olish", only: "Minecraft {mc} uchun bitta .jar fayl.", done: "Yuklanish boshlandi. Keyingisi: pastdagi o'rnatish qadamlari." }
  };
  var lang = "en";

  function paint() {
    $("go").textContent = T[lang].free;
    $("note").textContent = T[lang].only.replace("{mc}", $("mc").value);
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
  document.querySelectorAll("[data-set]").forEach(function (b) {
    b.addEventListener("click", function () { setLang(b.dataset.set, true); });
  });
  $("get").addEventListener("submit", function (e) {
    e.preventDefault();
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
