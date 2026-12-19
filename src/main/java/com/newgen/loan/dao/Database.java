package com.newgen.loan.dao;

import com.newgen.loan.utility.Config;
import java.sql.*;

public final class Database {
  private final Config config;

  public Database(Config config) {
    this.config = config;
  }

  public Connection open() throws SQLException {
    return DriverManager.getConnection(
        config.env(
            "LOAN_DB_URL",
            "db.url",
            "jdbc:mysql://localhost:3306/newgen_loan?connectionTimeZone=LOCAL"),
        config.env("LOAN_DB_USER", "db.user", "loan_app"),
        config.env("LOAN_DB_PASSWORD", "db.password", ""));
  }

  @FunctionalInterface
  public interface Work<T> {
    T apply(Connection connection) throws Exception;
  }

  public <T> T transaction(Work<T> work) throws Exception {
    try (Connection c = open()) {
      c.setAutoCommit(false);
      try {
        T result = work.apply(c);
        c.commit();
        return result;
      } catch (Exception e) {
        try {
          c.rollback();
        } catch (SQLException rollback) {
          e.addSuppressed(rollback);
        }
        throw e;
      }
    }
  }
}
