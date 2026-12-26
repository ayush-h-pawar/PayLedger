const $ = (s) => document.querySelector(s),
  main = $("main"),
  dialog = $("dialog"),
  brand = '<div class="brand"><img src="logo.svg" alt="">PayLedger</div>',
  pages = [
    "Overview",
    "Payments",
    "Risk review",
    "Settlement",
    "Cases",
    "Ledger",
    "Audit",
    "Team",
  ];
let d = {},
  page = "Overview",
  query = "",
  filter = "",
  busy = false,
  timer;
const esc = (v) =>
    String(v ?? "")
      .replaceAll("&", "&amp;")
      .replaceAll("<", "&lt;")
      .replaceAll(">", "&gt;")
      .replaceAll('"', "&quot;"),
  money = (v) =>
    "₹" + Number(v).toLocaleString("en-IN", { minimumFractionDigits: 2 }),
  tag = (v) => `<span class="tag ${esc(v)}">${esc(v)}</span>`,
  btn = (s, a = s, c = "") =>
    `<button type=button class="${c}" data-a="${a}">${s}</button>`,
  field = (title, n, type = "text", value = "", attr = "required") =>
    `<label>${title}</label><input name="${n}" aria-label="${title}" type="${type}" value="${esc(value)}" ${attr}>`;
function animate() {
  const canvas = $("canvas");
  if (!canvas) return;
  let ctx = canvas.getContext("2d"),
    hero = canvas.parentNode.classList.contains("hero");
  function draw(time) {
    if (!canvas.isConnected) return;
    const w = canvas.clientWidth,
      h = canvas.clientHeight,
      r = hero ? Math.min(w * 0.21, h * 0.84) : Math.min(w * 0.49, h * 0.42);
    canvas.width = w * 2;
    canvas.height = h * 2;
    ctx.scale(2, 2);
    ctx.translate(w * (hero ? 0.81 : 0.66), h * (hero ? 0.62 : 0.8));
    ctx.rotate(-0.38);
    for (let i = 0; i < 3600; i++) {
      let y = 1 - i / 1800,
        a = i * 2.39996 + time * 0.00015,
        k = Math.sqrt(1 - y * y),
        z = k * Math.sin(a),
        x = k * Math.cos(a);
      if (z < 0) continue;
      ctx.fillStyle = "rgba(153,132,255," + (0.16 + 0.75 * z) + ")";
      ctx.fillRect(x * r, y * r, 1.7, 1.7);
    }
    for (let i = 0; i < 5; i++) {
      ctx.rotate(0.27);
      ctx.strokeStyle = "#9684ff77";
      ctx.beginPath();
      ctx.ellipse(0, 0, r * 1.22, r * (0.22 + i * 0.038), 0, 0, 7);
      ctx.stroke();
      let a = time * 0.00048 + i * 7;
      ctx.beginPath();
      ctx.arc(
        r * 1.22 * Math.cos(a),
        r * (0.22 + i * 0.038) * Math.sin(a),
        3,
        0,
        7,
      );
      ctx.shadowColor = "#906dff";
      ctx.shadowBlur = 18;
      ctx.fillStyle = "#fff";
      ctx.fill();
      ctx.shadowBlur = 0;
    }
    if (!matchMedia("(prefers-reduced-motion: reduce)").matches)
      setTimeout(() => requestAnimationFrame(draw), 40);
  }
  draw(0);
}
function auth(reg = false) {
  main.innerHTML = `<div class=auth><div class=art><canvas></canvas>${brand}<article><h1>Every payment<br><em>accounted for.</em></h1><p>Screen payments, trace ledger entries and resolve settlement differences in one workspace.</p></article><small>PAYLEDGER &nbsp; / &nbsp; PAYMENT OPERATIONS</small></div><section><form data-op="${reg ? "register" : "login"}"><div class=kicker>Payment workspace</div><h2>${reg ? "Create your account" : "Welcome back"}</h2><p>${reg ? "Create a workspace or join your team." : "Sign in to manage your payments."}</p>${field("Email address", "email", "email") + field("Password", "password", "password", "", "required minlength=10 maxlength=128")}<small>Minimum 10 characters</small>${reg ? field("Invitation or setup code", "code", "text", "", "") + "<small>Local users may leave this blank. Hosted registration requires a code.</small>" : ""}<div class=error></div><button class=primary>${reg ? "Create account" : "Sign in"} &nbsp; →</button><p>${reg ? "Already registered?" : "New to PayLedger?"} ${btn(reg ? "Sign in" : "Create account", reg ? "login" : "register", "link")}</p></form></section></div>`;
  animate();
}
function toast(t) {
  clearTimeout(timer);
  $("output").textContent = t;
  timer = setTimeout(() => ($("output").textContent = ""), 3500);
}
async function run(op, values = {}) {
  if (busy) return;
  busy = true;
  try {
    const res = await fetch("/api", {
        method: "POST",
        headers: { "X-PayLedger": "1", "Content-Type": "application/json" },
        body: JSON.stringify({ ...values, op }),
      }),
      next = await res.json();
    if (next.error) throw Error(next.error);
    if (!next.email) {
      dialog.close();
      d = {};
      page = "Overview";
      query = filter = "";
      auth();
      return;
    }
    if (op === "state" && d.email === next.email) {
      if ($(".live")) $(".live").textContent = "Connected";
      if (JSON.stringify(next) !== JSON.stringify(d)) {
        d = next;
        rows();
        stats();
      }
      return;
    }
    d = next;
    dialog.close();
    if (op === "create") {
      page = "Payments";
      query = filter = "";
    }
    render();
    if (d.code)
      popup(
        "Team invitation",
        "Share this single-use code privately. It expires in 24 hours.",
        '<input readonly value="' + d.code + '">',
      );
    else if (!["state", "register", "login"].includes(op))
      toast("Changes saved");
  } catch (e) {
    if (op === "state" && $(".live")) $(".live").textContent = "Offline";
    let err = dialog.open ? $("dialog .error") : $("main .error");
    if (err) err.textContent = e.message;
    else toast(e.message);
  } finally {
    busy = false;
  }
}
const queues = {
  "Risk review": ["Held", "Rejected"],
  Settlement: ["Pending", "Confirmed", "Failed"],
  Cases: ["Open", "Investigating", "Reversed"],
};
function stats() {
  if (!$(".stats")) return;
  let p = d.payments,
    m = p.filter((t) => t.status === "Matched");
  $(".stats").innerHTML = [
    ["Payments", p.length, "Payments", "All submissions"],
    [
      "Matched value",
      money(
        m.reduce((n, t) => n + Math.round(Number(t.amount) * 100), 0) / 100,
      ),
      "Ledger",
      m.length + " matched",
    ],
    [
      "Risk holds",
      p.filter((t) => t.status === "Held").length,
      "Risk review",
      "Awaiting decision",
    ],
    [
      "Active cases",
      p.filter((t) => ["Open", "Investigating"].includes(t.status)).length,
      "Cases",
      "Needs attention",
    ],
  ]
    .map(([title, v, a, s]) =>
      btn(
        "<small>" + title + "</small><b>" + v + "</b><span>" + s + " ↗</span>",
        a,
      ),
    )
    .join("");
}
function render() {
  let home = page === "Overview";
  main.innerHTML = `<header>${brand}<div class=flex><span class=live>Connected</span><small>${esc(d.email)} · ${d.role}</small>${btn("Sign out", "logout")}</div></header><nav>${pages
    .filter((p) => p !== "Team" || d.role === "Admin")
    .map((p) => btn(p, p, p === page ? "active" : ""))
    .join(
      "",
    )}</nav><section class=workspace>${home ? `<div class=hero><canvas></canvas><div class=kicker>Operations overview &nbsp; / &nbsp; INR</div><h2>Payment control <em>center</em></h2><p>Track every transfer from review to reconciliation.</p>${btn(d.role === "Reviewer" ? "Review payments" : "+ New payment", d.role === "Reviewer" ? "Risk review" : "new", "primary")}</div><div class=stats></div>` : `<div class=bar><h2>${page}</h2>${page === "Payments" && d.role !== "Reviewer" ? btn("+ New payment", "new", "primary") : page === "Team" ? btn("+ Invite member", "invite", "primary") : ""}</div><p class=sub>${{ "Risk review": "High value, watchlist and rapid payments require review.", Settlement: "Record a simulated confirmation or failure, then reconcile against the journal.", Cases: "Investigate differences and document reversals.", Ledger: "Each row posts the same amount to debit and credit.", Audit: "Workspace activity in chronological order, newest first.", Team: "Manage workspace membership and access.", Payments: "Search by reference, account, amount or status." }[page]}</p><div class=tools><input placeholder="Search records" aria-label=Search value="${esc(query)}">${page === "Payments" ? '<select aria-label=Status><option value="">All statuses</option>' + ["Held", "Rejected", "Pending", "Confirmed", "Failed", "Matched", "Open", "Investigating", "Reversed"].map((v) => "<option " + (filter === v ? "selected" : "") + ">" + v + "</option>").join("") + "</select>" : ""}${btn("Export CSV ↓", "export")}</div>`}
 <div class=panel><div class=bar><h3>${home ? "Recent payments" : page + " records"}</h3>${home ? btn("View all →", "Payments", "link") : "<small id=count></small>"}</div><div class=scroll></div></div><footer>PayLedger &nbsp; · &nbsp; Simulated settlement &nbsp; · &nbsp; INR &nbsp; · &nbsp; Times in UTC &nbsp; · &nbsp; Developed by Ayush Pawar</footer></section>`;
  if ($(".tools input"))
    $(".tools input").oninput = (e) => {
      query = e.target.value;
      rows();
    };
  if ($(".tools select"))
    $(".tools select").onchange = (e) => {
      filter = e.target.value;
      rows();
    };
  stats();
  rows();
  animate();
}
function records() {
  return (
    { Team: d.team, Ledger: d.journal, Audit: d.events }[page] || d.payments
  ).filter(
    (t) =>
      (!queues[page] || queues[page].includes(t.status)) &&
      (!filter || t.status === filter) &&
      Object.values(t).join(" ").toLowerCase().includes(query.toLowerCase()),
  );
}
function rows() {
  let list = records(),
    keys = (
      {
        Team: "email accesslevel active",
        Ledger: "ref kind dr cr amount created",
        Audit: "created actor ref event",
      }[page] || "ref src dst amount reported risk status"
    ).split(" ");
  if ($("#count")) $("#count").textContent = list.length + " records";
  if (page === "Overview") list = list.slice(0, 6);
  const labels = {
    ref: "Reference",
    src: "From",
    dst: "To",
    dr: "Debit",
    cr: "Credit",
    accesslevel: "Role",
    created: "Time",
    reported: "Confirmed",
  };
  $(".scroll").innerHTML = list.length
    ? `<table><thead><tr>${keys.map((k) => "<th>" + (labels[k] || k[0].toUpperCase() + k.slice(1)) + "</th>").join("")}<th></th></tr></thead><tbody>${list
        .map((t) => {
          let actions = t.status
            ? (d.role === "Operator"
                ? []
                : {
                    Held: ["Approve", "Reject"],
                    Pending: ["Confirm", "Fail"],
                    Confirmed: ["Reconcile"],
                    Failed: ["Reconcile"],
                    Open: ["Investigate"],
                    Investigating: ["Resolve"],
                  }[t.status] || []
              ).concat("Details")
            : page === "Team" && t.email !== d.email
              ? [t.active === "TRUE" ? "Disable" : "Enable"]
              : [];
          return (
            '<tr data-id="' +
            esc(t.email || t.ref) +
            '">' +
            keys
              .map(
                (k) =>
                  '<td class="' +
                  (k === "event" ? "wrap" : "") +
                  '">' +
                  (t[k] == null
                    ? "—"
                    : ["amount", "reported"].includes(k)
                      ? money(t[k])
                      : ["risk", "status", "active"].includes(k)
                        ? tag(t[k])
                        : k === "created"
                          ? t[k].slice(0, 19)
                          : esc(t[k])) +
                  "</td>",
              )
              .join("") +
            "<td>" +
            actions.map((a) => btn(a)).join("") +
            "</td></tr>"
          );
        })
        .join("")}</tbody></table>`
    : "<p class=empty>No records here yet.</p>";
}
function popup(title, desc, html, op = "", ref = "") {
  dialog.innerHTML = `<div class=bar><h3>${title}</h3>${btn("×", "close")}</div><p class=sub>${desc}</p><form data-op="${op}" data-ref="${esc(ref)}">${html}<div class=error></div>${op ? "<button class=primary>Submit</button>" : ""}</form>`;
  dialog.showModal();
}
document.onsubmit = (e) => {
  e.preventDefault();
  let f = e.target;
  if (f.dataset.op)
    run(f.dataset.op, {
      ref: f.dataset.ref,
      ...Object.fromEntries(new FormData(f)),
    });
};
document.onclick = (e) => {
  let b = e.target.closest("[data-a]");
  if (!b) return;
  let a = b.dataset.a,
    ref = b.closest("tr")?.dataset.id,
    t = d.payments?.find((p) => p.ref === ref);
  if (pages.includes(a)) {
    page = a;
    query = filter = "";
    render();
  } else if (a === "register" || a === "login") auth(a === "register");
  else if (a === "logout") run(a);
  else if (a === "close") dialog.close();
  else if (a === "new")
    popup(
      "New payment",
      "Use simulated accounts. Amounts from ₹1,00,000 require review.",
      field(
        "Reference",
        "ref",
        "text",
        "PL-" + crypto.getRandomValues(new Uint32Array(1))[0],
      ) +
        field("Debit account", "src") +
        field("Beneficiary", "dst") +
        field(
          "Amount (INR)",
          "amount",
          "number",
          "",
          "required min=0.01 step=0.01",
        ),
      "create",
    );
  else if (a === "invite")
    popup(
      "Invite member",
      "Operators submit payments. Reviewers decide holds and settle payments.",
      "<select name=note><option>Operator</option><option>Reviewer</option></select>",
      a,
    );
  else if (a === "export") {
    let r = records();
    if (!r.length) return toast("No records to export");
    let keys = [...new Set(r.flatMap(Object.keys))],
      csv = [keys, ...r.map((t) => keys.map((k) => t[k] || ""))]
        .map((row) =>
          row
            .map(
              (v) =>
                '"' + v.replace(/^[=+@-]/, "'$&").replaceAll('"', '""') + '"',
            )
            .join(","),
        )
        .join("\r\n"),
      link = document.createElement("a");
    link.href = URL.createObjectURL(new Blob([csv], { type: "text/csv" }));
    link.download = "PayLedger-" + page + ".csv";
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 1000);
  } else if (a === "Details")
    popup(
      esc(ref),
      esc(t.maker) + " · " + money(t.amount),
      d.events
        .filter((v) => v.ref === ref)
        .map(
          (v) =>
            "<p class=wrap>" +
            esc(v.event) +
            "</p><small>" +
            esc(v.actor) +
            " · " +
            v.created.slice(0, 19) +
            "</small><hr>",
        )
        .join(""),
    );
  else if (["Enable", "Disable"].includes(a))
    popup(
      a + " access",
      esc(ref),
      '<input type=hidden name=note value="' + esc(ref) + '">',
      "toggle",
    );
  else
    popup(
      a + " payment",
      esc(ref) +
        " · " +
        money(t.amount) +
        (a === "Resolve"
          ? " · Reverse any outstanding reserve and close this case."
          : a === "Confirm"
            ? " · Enter the amount reported by the settlement provider."
            : ""),
      a === "Confirm"
        ? field(
            "Reported amount (INR)",
            "amount",
            "number",
            t.amount,
            "required min=0.01 step=0.01",
          )
        : a === "Resolve"
          ? field("Resolution note", "note")
          : "",
      a,
      ref,
    );
};
run("state");
setInterval(() => {
  if (d.email && !document.hidden && !dialog.open) run("state");
}, 3000);
