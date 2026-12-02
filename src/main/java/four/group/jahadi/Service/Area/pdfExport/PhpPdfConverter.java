package four.group.jahadi.Service.Area.pdfExport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PhpPdfConverter {

  @Value("${app.pdf.service.dir:/absolute/path/to/pdf-service}")
  private String serviceDir;

  @Value("${app.pdf.service.php-bin:php}")
  private String phpBin;

  @Value("${app.pdf.service.timeout-seconds:30}")
  private int timeoutSeconds;

  public byte[] convertHtmlToPdf(String html) {
    Path inputFile = null;
    Path outputFile = null;
    Path logFile = null;
    Process process = null;

    try {
      Path tmpDir = Paths.get(serviceDir, "tmp");
      Files.createDirectories(tmpDir);

      String uniqueId = UUID.randomUUID().toString();
      inputFile = tmpDir.resolve("in-" + uniqueId + ".html");
      outputFile = tmpDir.resolve("out-" + uniqueId + ".pdf");

      Files.write(inputFile, html.getBytes(StandardCharsets.UTF_8));
      logFile = tmpDir.resolve("log-" + uniqueId + ".txt");

      ProcessBuilder pb =
          new ProcessBuilder(
              phpBin,
              Paths.get(serviceDir, "generate_pdf.php").toString(),
              inputFile.toString(),
              outputFile.toString());
      pb.directory(Paths.get(serviceDir).toFile());
      pb.redirectErrorStream(true);

      // Drain output to a private temporary file so a noisy/hung child cannot block the timeout.
      pb.redirectOutput(logFile.toFile());
      process = pb.start();

      boolean finished = process.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS);

      if (!finished) {
        process.destroyForcibly();
        throw new RuntimeException("PHP conversion timed out");
      }

      String processOutput = Files.readString(logFile, StandardCharsets.UTF_8);
      int exitCode = process.exitValue();
      if (exitCode != 0) {
        throw new RuntimeException("PHP failed (exit " + exitCode + "): " + processOutput);
      }

      if (!Files.exists(outputFile)) {
        throw new RuntimeException("PDF not created by PHP");
      }

      byte[] result = Files.readAllBytes(outputFile);
      if (result.length < 5 || !new String(result, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"))
        throw new RuntimeException("Invalid PDF output from PHP");
      return result;

    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new RuntimeException("PDF conversion interrupted", e);
    } catch (IOException e) {
      throw new RuntimeException("PDF conversion failed", e);

    } finally {
      if (process != null && process.isAlive()) {
        process.destroyForcibly();
        try {
          process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
      deleteQuietly(logFile);
      deleteQuietly(inputFile);
      deleteQuietly(outputFile);
    }
  }

  private void deleteQuietly(Path path) {
    if (path == null) return;
    try {
      Files.deleteIfExists(path);
    } catch (IOException ignored) {
    }
  }
}
