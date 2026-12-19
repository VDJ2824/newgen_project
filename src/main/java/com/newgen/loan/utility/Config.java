package com.newgen.loan.utility;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.Properties;

public final class Config {
  private final Properties values = new Properties();

  public Config() throws IOException {
    this(Path.of("config.properties"));
  }

  public Config(Path path) throws IOException {
    if (Files.exists(path))
      try (var in = Files.newInputStream(path)) {
        values.load(in);
      }
  }

  public String get(String key, String fallback) {
    return values.getProperty(key, fallback);
  }

  public String env(String name, String key, String fallback) {
    String v = System.getenv(name);
    return v == null ? get(key, fallback) : v;
  }

  public ZoneId zone() {
    return ZoneId.of(get("business.zone", "Asia/Kolkata"));
  }

  public LocalDate date() {
    String date = get("business.date", "");
    return date.isBlank() ? LocalDate.now(zone()) : LocalDate.parse(date);
  }

  public LocalDateTime now() {
    return date().atTime(LocalTime.now(zone()));
  }

  public Path output() {
    return Path.of(get("output.dir", "output"));
  }
}
