import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Java 17 end-to-end demo of the packaged console, including process restarts. Run from the project
 * directory: java --source 17 scripts/ConsoleSmoke.java Requires LOAN_SMOKE_URL pointing to an
 * existing isolated loan_test schema. Uses only the JDK; application JDBC dependencies are inside
 * the runnable JAR.
 */
public final class ConsoleSmoke {
  private final Path root = Path.of("").toAbsolutePath();
  private final List<String> logs = new ArrayList<>();
  private final Path work;
  private final Properties config = new Properties();

  private ConsoleSmoke() throws Exception {
    String url = System.getenv("LOAN_SMOKE_URL");
    check(
        url != null && url.matches("jdbc:mysql://[^/]+/loan_test[A-Za-z0-9_]*(\\?.*)?"),
        "Set LOAN_SMOKE_URL to an existing isolated loan_test schema");
    check(Files.exists(root.resolve("pom.xml")), "Run from the loan-origination project directory");
    check(
        Files.exists(root.resolve("target/mini-loan-1.0.0.jar")),
        "Build the application with mvn package first");
    work = Files.createTempDirectory("loan-java-console-");
    config.setProperty("db.url", url);
    config.setProperty("db.user", System.getenv().getOrDefault("LOAN_SMOKE_USER", "root"));
    config.setProperty("db.password", System.getenv().getOrDefault("LOAN_SMOKE_PASSWORD", ""));
    config.setProperty("business.date", "2026-10-26");
    config.setProperty("core.interval.seconds", "3600");
    config.setProperty("output.dir", root.resolve("output/smoke").toString());
    saveConfig();
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new IllegalStateException(message);
  }

  private void saveConfig() throws Exception {
    try (OutputStream out = Files.newOutputStream(work.resolve("config.properties"))) {
      config.store(out, "Isolated fictional console demonstration");
    }
  }

  private String run(String... commands) throws Exception {
    Path transcript = work.resolve("launch-" + (logs.size() + 1) + ".txt");
    Path java = Path.of(System.getProperty("java.home"), "bin", "java");
    ProcessBuilder builder =
        new ProcessBuilder(
            java.toString(), "-jar", root.resolve("target/mini-loan-1.0.0.jar").toString());
    builder.directory(work.toFile());
    builder.environment().keySet().removeIf(key -> key.startsWith("LOAN_DB_"));
    builder.redirectErrorStream(true).redirectOutput(transcript.toFile());
    Process process = builder.start();
    try {
      try (OutputStream input = process.getOutputStream()) {
        input.write(
            ("JAVA_DEMO\n" + String.join("\n", commands) + "\n").getBytes(StandardCharsets.UTF_8));
      }
      check(process.waitFor(45, TimeUnit.SECONDS), "Console timed out; inspect " + transcript);
      String output = Files.readString(transcript);
      logs.add(output);
      check(process.exitValue() == 0, "Console exited unsuccessfully:\n" + output);
      for (String failure : List.of("Action failed:", "Startup failed:", "Utility failed;")) {
        check(!output.contains(failure), "Unexpected console failure:\n" + output);
      }
      return output;
    } finally {
      if (process.isAlive()) {
        process.destroyForcibly();
        process.waitFor(5, TimeUnit.SECONDS);
      }
    }
  }

  private static String captured(String output, String label) {
    var matcher = Pattern.compile(Pattern.quote(label) + ": (\\d+)").matcher(output);
    check(matcher.find(), "Missing " + label + " in console output");
    return matcher.group(1);
  }

  private static void contains(String output, String expected) {
    check(output.contains(expected), "Expected console output: " + expected + "\n" + output);
  }

  private void demonstrate() throws Exception {
    String mobile = Long.toString(ThreadLocalRandom.current().nextLong(9000000000L, 10000000000L));
    String customer =
        captured(
            run(
                "1",
                "Fictional Java Demo",
                "1996-10-26",
                mobile,
                "123 Fictional Java Lane",
                "TEST_ID",
                "FICTIONAL-JAVA",
                "0"),
            "Customer ID");

    // Search by all three fields, then create a PERSONAL draft.
    String personal =
        captured(
            run(
                "2",
                "customer_id",
                customer,
                "2",
                "name",
                "Fictional Java Demo",
                "2",
                "mobile",
                mobile,
                "3",
                customer,
                "PERSONAL",
                "JAVA01",
                "Fictional Java Branch",
                "90000",
                "12",
                "30000",
                "5000",
                "0"),
            "Application ID");

    // Edit while DRAFT, submit, perform both decisions, generate form, disburse, push, view.
    String approved =
        run(
            "4",
            personal,
            "PERSONAL",
            "JAVA01",
            "Fictional Java Branch",
            "100000",
            "12",
            "30000",
            "5000",
            "5",
            personal,
            "6",
            personal,
            "A",
            "7",
            personal,
            "A",
            "8",
            personal,
            "JAVA-" + mobile,
            "13",
            "9",
            personal,
            "10",
            personal,
            "14",
            personal,
            "0");
    contains(approved, "Eligible: true | EMI: INR 8,884.88 | FOIR: 46.28%");
    contains(approved, "status: EXIT");
    contains(approved, "Resulting status: UNDER_REVIEW");
    contains(approved, "Resulting status: CREDIT_APPROVAL");
    contains(approved, "Resulting status: APPROVED");
    contains(approved, "Resulting status: DISBURSED");

    contains(approved, "CORE_PUSH_COMPLETE");
    contains(approved, "application_form_");

    String education =
        captured(
            run(
                "3",
                customer,
                "EDUCATION",
                "JAVA02",
                "Fictional Education Branch",
                "100000",
                "84",
                "15000",
                "0",
                "0"),
            "Application ID");
    String decisions =
        run(
            "5",
            education,
            "6",
            education,
            "R",
            "Fictional reviewer rejection",
            "9",
            education,
            "3",
            customer,
            "PERSONAL",
            "JAVA01",
            "Fictional Java Branch",
            "100000",
            "12",
            "30000",
            "7000",
            "0");
    contains(decisions, "Eligible: true");
    contains(decisions, "status: REJECTED");
    String ineligible = captured(decisions, "Application ID");
    String rejected =
        run(
            "5",
            ineligible,
            "9",
            ineligible,
            "3",
            customer,
            "PERSONAL",
            "JAVA01",
            "Fictional Java Branch",
            "100000",
            "12",
            "30000",
            "5000",
            "0");
    contains(rejected, "Eligible: false");
    contains(rejected, "FOIR exceeds 50%");
    contains(rejected, "AUTO_REJECT");
    contains(rejected, "Resulting status: REJECTED");
    String pending = captured(rejected, "Application ID");
    contains(run("5", pending, "0"), "Eligible: true");

    // Advance the configured business date, restart, export overdue reviews twice, and run all six
    // reports.
    config.setProperty("business.date", "2026-10-29");
    saveConfig();
    String reports =
        run(
            "9",
            personal,
            "10",
            personal,
            "12",
            "12",
            "11",
            "1",
            "PERSONAL",
            "EXIT",
            "11",
            "2",
            "11",
            "3",
            "2026-10-26",
            "2026-10-29",
            "11",
            "4",
            "11",
            "5",
            "11",
            "6",
            "15",
            "0");
    contains(reports, "status: EXIT");
    contains(reports, "reference: JAVA-" + mobile);
    contains(reports, "alerts=0");
    for (String period : List.of("daily", "monthly", "quarterly")) {
      contains(reports, period + " overall");
      contains(reports, period + " by branch");
    }
    Path csv = root.resolve("output/smoke/pending_reviews_20261029.csv");
    contains(Files.readString(csv), "OverdueFlag");
    contains(Files.readString(csv), "\"Yes\"");
    try (var files = Files.list(root.resolve("output/smoke"))) {
      check(
          files.anyMatch(
              path ->
                  path.getFileName().toString().startsWith("application_form_")
                      && path.toString().endsWith(".txt")),
          "No generated Application Form");
    }

    StringBuilder summary =
        new StringBuilder("Java-only packaged console demo: PASS. ")
            .append(logs.size())
            .append(" separate JVM launches; persisted workflow through EXIT.\n")
            .append("Java runtime: ")
            .append(System.getProperty("java.version"))
            .append('\n')
            .append(
                "PERSONAL and EDUCATION; customer searches; draft edit; eligibility; decisions;"
                    + " form; ")
            .append(
                "disbursement; core push; six reports; overdue CSV; repeat alert safety;"
                    + " restart.\n")
            .append("Customer ID ")
            .append(customer)
            .append("; application ID ")
            .append(personal)
            .append("; fictional mobile ")
            .append(mobile)
            .append(".\n");
    for (int i = 0; i < logs.size(); i++) {
      summary.append("\n--- JVM launch ").append(i + 1).append(" ---\n").append(logs.get(i));
    }
    Files.writeString(root.resolve("docs/console-smoke.txt"), summary);
    System.out.println(summary.toString().lines().findFirst().orElseThrow());
  }

  private void close() throws Exception {
    try (var paths = Files.walk(work)) {
      for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
    }
  }

  public static void main(String[] args) throws Exception {
    ConsoleSmoke smoke = new ConsoleSmoke();
    try {
      smoke.demonstrate();
    } finally {
      smoke.close();
    }
  }
}
