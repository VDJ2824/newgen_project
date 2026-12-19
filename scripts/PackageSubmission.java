import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Creates the assessment archive from source, documents and the built application. */
public final class PackageSubmission {
  private static boolean include(Path relative) {
    String name = relative.toString().replace('\\', '/');
    return !relative.getFileName().toString().equals(".DS_Store")
        && !relative.getFileName().toString().startsWith("~$")
        && !name.endsWith(".py")
        && !name.equals("docs/briefs/user-request.txt")
        && !name.equals("docs/deck-layout.json")
        && !name.startsWith("docs/deck-previews/")
        && !name.equals("docs/relocation-build.txt")
        && !name.equals("docs/java17-environment.txt");
  }

  private static void add(ZipOutputStream zip, Path path) throws IOException {
    zip.putNextEntry(new ZipEntry(path.toString().replace('\\', '/')));
    Files.copy(path, zip);
    zip.closeEntry();
  }

  public static void main(String[] args) throws Exception {
    Path jar = Path.of("target/mini-loan-1.0.0.jar");
    if (!Files.isRegularFile(jar)) {
      throw new IllegalStateException("Run mvn clean package from the project directory first");
    }
    Path temporary = Path.of("submission.zip.tmp");
    try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
      for (String file :
          List.of(
              "README.md",
              "pom.xml",
              ".gitignore",
              "config.example.properties",
              "schema.sql",
              "reports.sql")) {
        add(zip, Path.of(file));
      }
      for (String directory : List.of("src", "scripts", "docs")) {
        try (var files = Files.walk(Path.of(directory))) {
          for (Path file :
              files
                  .filter(Files::isRegularFile)
                  .filter(PackageSubmission::include)
                  .sorted()
                  .toList()) {
            add(zip, file);
          }
        }
      }
      add(zip, jar);
    }
    Files.move(
        temporary, Path.of("submission.zip"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    System.out.println("Created submission.zip (source, tests, documents and runnable JAR)");
  }
}
