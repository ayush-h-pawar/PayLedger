import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.math.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.sql.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

class PayLedger {

  static Connection db;
  static Gson json = new Gson();
  static SecureRandom random = new SecureRandom();

  static String token() {
    byte[] b = new byte[24];
    random.nextBytes(b);
    return HexFormat.of().formatHex(b);
  }

  static String hash(String pass, String salt) throws Exception {
    return HexFormat.of().formatHex(
      SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(
          new PBEKeySpec(pass.toCharArray(), salt.getBytes(UTF_8), 600000, 256)
        )
        .getEncoded()
    );
  }

  static List<Map<String, String>> sql(
    String query,
    Object... args
  ) throws Exception {
    var rows = new ArrayList<Map<String, String>>();
    try (var st = db.prepareStatement(query)) {
      int i = 0;
      for (Object o : args) st.setObject(++i, o);
      if (st.execute()) try (var rs = st.getResultSet()) {
        while (rs.next()) {
          var row = new LinkedHashMap<String, String>();
          for (int k = 1; k <= rs.getMetaData().getColumnCount(); k++) row.put(
            rs.getMetaData().getColumnLabel(k).toLowerCase(Locale.ROOT),
            rs.getString(k)
          );
          rows.add(row);
        }
      }
    }
    return rows;
  }

  static Map<String, String> one(String q, Object... a) throws Exception {
    return sql(q, a).stream().findFirst().orElse(Map.of());
  }

  static void check(boolean b, String msg) {
    if (!b) throw new IllegalArgumentException(msg);
  }

  static void audit(
    String w,
    String u,
    String ref,
    String event
  ) throws Exception {
    sql(
      "insert into events(w,actor,ref,event) values(?,?,?,?)",
      w,
      u,
      ref,
      event
    );
  }

  static void post(
    String w,
    String ref,
    String dr,
    String cr,
    String amount,
    String kind
  ) throws Exception {
    sql(
      "insert into journal(w,ref,dr,cr,amount,kind) values(?,?,?,?,?,?)",
      w,
      ref,
      dr,
      cr,
      new BigDecimal(amount),
      kind
    );
  }

  static String digest(String raw) throws Exception {
    return HexFormat.of().formatHex(
      MessageDigest.getInstance("SHA-256").digest(raw.getBytes(UTF_8))
    );
  }

  static final boolean hosted = "true".equals(System.getenv("SECURE_COOKIE"));
  static final String setup = System.getenv().getOrDefault("SETUP_CODE", "");
  static Map<String, Long> blocked = new HashMap<>();

  static synchronized Object api(
    HttpExchange x,
    Map<String, String> f
  ) throws Exception {
    String op = f.getOrDefault("op", ""),
      u = f.getOrDefault("email", "").strip().toLowerCase(Locale.ROOT),
      pass = f.getOrDefault("password", ""),
      code = f.getOrDefault("code", "").strip(),
      ref = f.getOrDefault("ref", ""),
      amt = f.getOrDefault("amount", ""),
      note = f.getOrDefault("note", "").strip();
    String sid = Arrays.stream(
      Objects.toString(x.getRequestHeaders().getFirst("Cookie"), "").split(
        "; *"
      )
    )
      .filter(s -> s.startsWith("pl="))
      .findFirst()
      .orElse("pl=")
      .substring(3);
    if (op.equals("register") || op.equals("login")) {
      check(
        u.matches("[a-z0-9._+-]{1,60}@[a-z0-9.-]{1,80}\\.[a-z]{2,20}") &&
          pass.length() >= 10 &&
          pass.length() <= 128,
        "Enter a valid email and a 10–128 character password."
      );
      long now = System.currentTimeMillis();
      blocked.values().removeIf(end -> end <= now);
      check(blocked.size() < 4096, "Retry later");
      if (op.equals("register")) {
        if (hosted || !setup.isBlank()) {
          check(
            !code.isBlank(),
            "Enter a workspace invitation or initial setup code"
          );
          if (
            code.equals(setup) &&
            one("select email from users limit 1").isEmpty()
          ) code = "";
        }
        check(
          one("select email from users where email=?", u).isEmpty(),
          "Email already registered"
        );
        var invite = one(
          "select * from invites where code=? and expires>now()",
          digest(code)
        );
        check(
          code.isEmpty() || !invite.isEmpty(),
          "Invalid or expired invitation"
        );
        String w = invite.getOrDefault("w", token()),
          salt = token();
        sql(
          "insert into users values(?,?,?,?,?,true)",
          u,
          w,
          invite.getOrDefault("accesslevel", "Admin"),
          salt,
          hash(pass, salt)
        );
        sql("delete from invites where code=?", digest(code));
        audit(w, u, "Team", "Registered");
      }
      var user = one("select * from users where email=? and active", u);
      check(
        blocked.getOrDefault(u, 0L) < System.currentTimeMillis(),
        "Wait before retrying"
      );
      if (
        user.isEmpty() ||
        !hash(pass, user.get("salt")).equals(user.get("digest"))
      ) {
        blocked.put(u, System.currentTimeMillis() + 3000);
        throw new IllegalArgumentException("Invalid login");
      }
      sql("delete from sessions where sid=? or expires<now()", digest(sid));
      sid = token();
      sql(
        "insert into sessions values(?,?,dateadd('hour',8,now()))",
        digest(sid),
        u
      );
      x.getResponseHeaders().add(
        "Set-Cookie",
        "pl=" +
          sid +
          "; HttpOnly; SameSite=Strict; Path=/" +
          ("true".equals(System.getenv("SECURE_COOKIE")) ? "; Secure" : "")
      );
      audit(user.get("w"), u, "Session", "Signed in");
    }
    var me = one(
      "select users.* from sessions join users using(email) where sid=? and expires>now() and active",
      digest(sid)
    );
    if (me.isEmpty()) return Map.of();
    u = me.get("email");
    String w = me.get("w"),
      role = me.get("accesslevel");
    boolean admin = role.equals("Admin"),
      review = admin || role.equals("Reviewer");
    if (op.equals("logout")) {
      sql("delete from sessions where sid=?", digest(sid));
      audit(w, u, "Session", "Signed out");
      x.getResponseHeaders().add(
        "Set-Cookie",
        "pl=; Max-Age=0; Path=/; HttpOnly; SameSite=Strict"
      );
      return Map.of();
    }
    String invitation = "";
    if (op.equals("invite") || op.equals("toggle")) {
      check(admin, "Admin required");
      if (op.equals("invite")) {
        check(List.of("Reviewer", "Operator").contains(note), "Choose a role");
        invitation = token();
        sql(
          "insert into invites values(?,?,?,dateadd('day',1,now()))",
          digest(invitation),
          w,
          note
        );
        audit(w, u, "Team", "Invited " + note);
      } else {
        check(
          !note.equals(u) &&
            !one(
              "select email from users where w=? and email=?",
              w,
              note
            ).isEmpty(),
          "Invalid user"
        );
        sql("update users set active=not active where email=?", note);
        sql("delete from sessions where email=?", note);
        audit(w, u, note, "Changed access");
      }
    } else if (op.equals("create")) {
      check(!role.equals("Reviewer"), "Operator required");
      String src = f.get("src").strip(),
        dst = f.get("dst").strip();
      for (String a : List.of(src, dst))
        check(
          a.matches("[A-Za-z0-9][A-Za-z0-9 ._-]{1,39}") &&
            !a.equalsIgnoreCase("Clearing"),
          "Use 2–40 characters. Clearing is reserved."
        );
      check(
        !src.equalsIgnoreCase(dst) &&
          ref.matches("[A-Za-z0-9][A-Za-z0-9_-]{2,29}"),
        "Use different accounts and a unique reference"
      );
      check(
        one("select ref from payments where w=? and ref=?", w, ref).isEmpty(),
        "Reference already recorded"
      );
      check(
        amt.matches("[0-9]{1,9}(\\.[0-9]{1,2})?") &&
          new BigDecimal(amt).signum() > 0,
        "Invalid INR amount"
      );
      String reason =
        new BigDecimal(amt).compareTo(new BigDecimal("100000")) >= 0
          ? "High value"
          : dst.toLowerCase(Locale.ROOT).contains("review")
            ? "Beneficiary watch"
            : sql(
                  "select ref from payments where w=? and lower(src)=lower(?) and created>dateadd('minute',-5,now())",
                  w,
                  src
                ).size() >= 3
              ? "Rapid activity"
              : "Clear";
      boolean held = !reason.equals("Clear");
      sql(
        "insert into payments(w,ref,src,dst,amount,risk,status,maker) values(?,?,?,?,?,?,?,?)",
        w,
        ref,
        src,
        dst,
        new BigDecimal(amt),
        reason,
        held ? "Held" : "Pending",
        u
      );
      if (!held) post(w, ref, src, "Clearing", amt, "Reserve");
      audit(w, u, ref, "Submitted · " + reason);
    } else if (
      !List.of("login", "register", "state", "invite", "toggle").contains(op)
    ) {
      check(review, "Reviewer required");
      var t = one("select * from payments where w=? and ref=?", w, ref);
      check(!t.isEmpty(), "Unknown reference");
      String s = t.get("status"),
        a = t.get("amount"),
        src = t.get("src"),
        dst = t.get("dst");
      switch (op) {
        case "Approve", "Reject" -> {
          check(s.equals("Held"), "Already reviewed");
          check(
            (!hosted && admin) || !u.equals(t.get("maker")),
            "Separate reviewer required"
          );
          s = op.equals("Approve") ? "Pending" : "Rejected";
          if (s.equals("Pending")) post(w, ref, src, "Clearing", a, "Reserve");
        }
        case "Confirm", "Fail" -> {
          check(s.equals("Pending"), "Already processed");
          boolean ok = op.equals("Confirm");
          if (ok) check(
            amt.matches("[0-9]{1,9}(\\.[0-9]{1,2})?") &&
              new BigDecimal(amt).signum() > 0,
            "Enter the confirmed amount"
          );
          sql(
            "insert into confirmations values(?,?,?,?)",
            w,
            ref,
            ok ? new BigDecimal(amt) : BigDecimal.ZERO,
            op
          );
          s = ok ? "Confirmed" : "Failed";
          if (!ok) post(w, ref, "Clearing", src, a, "Reverse");
        }
        case "Reconcile" -> {
          check(
            List.of("Confirmed", "Failed").contains(s),
            "Confirmation required"
          );
          var row = one(
            "select c.amount external,j.amount booked from confirmations c join journal j using(w,ref) where c.w=? and c.ref=? and j.kind='Reserve'",
            w,
            ref
          );
          boolean match = row.get("external").equals(row.get("booked"));
          s = match ? "Matched" : "Open";
          if (match) post(w, ref, "Clearing", dst, a, "Release");
        }
        case "Investigate" -> {
          check(s.equals("Open"), "Open case required");
          s = "Investigating";
        }
        case "Resolve" -> {
          check(
            s.equals("Investigating") &&
              note.length() >= 5 &&
              note.length() <= 200,
            "Add a resolution note (5–200 characters)"
          );
          if (
            one(
              "select kind from journal where w=? and ref=? and kind='Reverse'",
              w,
              ref
            ).isEmpty()
          ) post(w, ref, "Clearing", src, a, "Reverse");
          s = "Reversed";
        }
        default -> throw new IllegalArgumentException("Unknown action");
      }
      sql("update payments set status=? where w=? and ref=?", s, w, ref);
      audit(
        w,
        u,
        ref,
        op + " → " + s + (op.equals("Resolve") ? " · " + note : "")
      );
    }
    return Map.of(
      "email",
      u,
      "role",
      role,
      "code",
      invitation,
      "team",
      admin
        ? sql("select email,accesslevel,active from users where w=?", w)
        : List.of(),
      "payments",
      sql(
        "select p.ref,src,dst,p.amount,risk,status,maker,created,c.amount reported from payments p left join confirmations c using(w,ref) where p.w=? order by created desc",
        w
      ),
      "journal",
      sql(
        "select ref,kind,dr,cr,amount,created from journal where w=? order by id desc",
        w
      ),
      "events",
      sql(
        "select actor,ref,event,created from events where w=? order by id desc",
        w
      )
    );
  }

  static byte[] request(HttpExchange x) throws Exception {
    byte[] body = x.getRequestBody().readNBytes(8193);
    check(body.length <= 8192, "Request too large");
    return process(x, body);
  }

  static synchronized byte[] process(
    HttpExchange x,
    byte[] body
  ) throws Exception {
    try {
      check(
        "POST".equals(x.getRequestMethod()) &&
          "1".equals(x.getRequestHeaders().getFirst("X-PayLedger")),
        "Invalid request"
      );
      Map<String, String> f = json.fromJson(
        new String(body, UTF_8),
        new com.google.gson.reflect.TypeToken<
          Map<String, String>
        >() {}.getType()
      );
      check(f != null && !f.containsValue(null), "Missing input");
      byte[] out = json.toJson(api(x, f)).getBytes(UTF_8);
      db.commit();
      return out;
    } catch (Exception e) {
      db.rollback();
      throw e;
    }
  }

  public static void main(String[] args) throws Exception {
    if (hosted && setup.length() < 32) throw new IllegalStateException(
      "Provide SETUP_CODE with at least 32 random characters"
    );
    System.setProperty("sun.net.httpserver.maxReqTime", "15");
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    db = DriverManager.getConnection("jdbc:h2:./data/payledger", "sa", "");
    for (String table : List.of(
      "users(email varchar primary key,w varchar,accesslevel varchar,salt varchar,digest varchar,active boolean)",
      "invites(code varchar primary key,w varchar,accesslevel varchar,expires timestamp)",
      "sessions(sid varchar primary key,email varchar,expires timestamp)",
      "payments(w varchar,ref varchar,src varchar,dst varchar,amount decimal(14,2),risk varchar,status varchar,maker varchar,created timestamp default now(),primary key(w,ref))",
      "confirmations(w varchar,ref varchar,amount decimal(14,2),outcome varchar,primary key(w,ref))",
      "events(id bigint generated by default as identity,w varchar,actor varchar,ref varchar,event varchar,created timestamp default now())",
      "journal(id bigint generated by default as identity,w varchar,ref varchar,kind varchar,dr varchar,cr varchar,amount decimal(14,2) check(amount>0),created timestamp default now(),unique(w,ref,kind))"
    ))
      sql("create table if not exists " + table);
    db.setAutoCommit(false);
    int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8790"));
    var server = HttpServer.create(
      new InetSocketAddress(
        System.getenv().getOrDefault("BIND", "127.0.0.1"),
        port
      ),
      32
    );
    server.createContext("/", x -> {
      String path = x.getRequestURI().getPath();
      byte[] b;
      int status = 200;
      var h = x.getResponseHeaders();
      h.set("X-Content-Type-Options", "nosniff");
      h.set("Referrer-Policy", "no-referrer");
      h.set("X-Frame-Options", "DENY");
      if (hosted) h.set("Strict-Transport-Security", "max-age=31536000");
      h.set("Cache-Control", "no-store");
      h.set(
        "Content-Security-Policy",
        "default-src 'self'; style-src 'self'; object-src 'none'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'"
      );
      h.set("Content-Type", "application/json; charset=utf-8");
      try {
        if (path.equals("/health")) b = "{\"ready\":true}".getBytes(UTF_8);
        else if (path.equals("/api")) b = request(x);
        else {
          String file = path.equals("/") ? "index.html" : path.substring(1);
          var mime = Map.of(
            "index.html",
            "text/html",
            "app.js",
            "text/javascript",
            "ui.css",
            "text/css",
            "logo.svg",
            "image/svg+xml"
          );
          check(mime.containsKey(file), "Missing page");
          h.set("Content-Type", mime.get(file) + "; charset=utf-8");
          b = Files.readAllBytes(Path.of("web", file));
        }
      } catch (Exception e) {
        status = 400;
        if (!(e instanceof IllegalArgumentException)) e.printStackTrace();
        b = json
          .toJson(
            Map.of(
              "error",
              e instanceof IllegalArgumentException
                ? e.getMessage()
                : "Request could not be processed"
            )
          )
          .getBytes(UTF_8);
      }
      x.sendResponseHeaders(status, b.length);
      try (var out = x.getResponseBody()) {
        out.write(b);
      }
    });
    server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(8));
    server.start();
    System.out.println("PayLedger http://127.0.0.1:" + port);
  }
}
