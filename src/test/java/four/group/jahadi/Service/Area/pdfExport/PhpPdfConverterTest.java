package four.group.jahadi.Service.Area.pdfExport;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

class PhpPdfConverterTest {
  @TempDir Path directory;

  PhpPdfConverter converter(String script, int seconds) throws Exception {
    Files.writeString(directory.resolve("generate_pdf.php"), script);
    var pdf = new PhpPdfConverter();
    ReflectionTestUtils.setField(pdf, "serviceDir", directory.toString());
    ReflectionTestUtils.setField(pdf, "phpBin", "php");
    ReflectionTestUtils.setField(pdf, "timeoutSeconds", seconds);
    return pdf;
  }

  void clean() throws Exception {
    try (var files = Files.list(directory.resolve("tmp"))) {
      assertEquals(0, files.count());
    }
  }

  @Test
  void actualConversionErrorsPropagateAndTemporaryPatientContentIsRemoved() throws Exception {
    var pdf = converter("<?php fwrite(STDERR,'synthetic failure');exit(3);", 3);
    assertTrue(
        assertThrows(RuntimeException.class, () -> pdf.convertHtmlToPdf("private synthetic text"))
            .getMessage()
            .contains("exit 3"));
    clean();
    assertFalse(Thread.currentThread().isInterrupted());
  }

  @Test
  void nonPdfAndMissingOutputCannotBecomeSuccessfulDownload() throws Exception {
    var pdf = converter("<?php file_put_contents($argv[2],'NOT PDF');", 3);
    assertThrows(RuntimeException.class, () -> pdf.convertHtmlToPdf("x"));
    clean();
    var missing = converter("<?php exit(0);", 3);
    assertThrows(RuntimeException.class, () -> missing.convertHtmlToPdf("x"));
    clean();
  }

  @Test
  void hungNoisyProcessHonorsTimeoutAndCleansUp() throws Exception {
    var pdf = converter("<?php echo str_repeat('x',200000);sleep(8);", 1);
    long start = System.nanoTime();
    assertTrue(
        assertThrows(RuntimeException.class, () -> pdf.convertHtmlToPdf("x"))
            .getMessage()
            .contains("timed out"));
    assertTrue((System.nanoTime() - start) / 1e9 < 5);
    clean();
  }
}
