package tn.supcom.secureproof.worker;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionLaunch;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Builds the test corpus programmatically (no binary fixtures in the repo). */
final class TestPdfs {

    static final String LOREM = "SecureProof protege les documents PDF sensibles contre les fuites. ";

    private TestPdfs() {}

    /** A typical text report: several pages, many lines, a few vector shapes. */
    static PDDocument textReport(int pages, int linesPerPage) throws IOException {
        PDDocument doc = new PDDocument();
        PDType1Font font = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN);
        for (int p = 0; p < pages; p++) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.addRect(50.5f, 40.25f, 495.125f, 760.75f);
                cs.stroke();
                cs.moveTo(60.333f, 780.5f);
                cs.lineTo(535.75f, 780.5f);
                cs.stroke();
                cs.beginText();
                cs.setFont(font, 10);
                cs.newLineAtOffset(60, 760);
                for (int l = 0; l < linesPerPage; l++) {
                    cs.showText("Page " + (p + 1) + " ligne " + (l + 1) + " - " + LOREM);
                    cs.newLineAtOffset(0, -12.5f);
                }
                cs.endText();
            }
        }
        return doc;
    }

    static PDDocument blankPages(int pages) {
        PDDocument doc = new PDDocument();
        for (int i = 0; i < pages; i++) doc.addPage(new PDPage(PDRectangle.A4));
        return doc;
    }

    static Path save(PDDocument doc, Path file) throws IOException {
        try (doc) {
            doc.save(file.toFile());
        }
        return file;
    }

    static PDDocument withOpenActionJavaScript() throws IOException {
        PDDocument doc = textReport(1, 5);
        doc.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert('x');"));
        return doc;
    }

    static PDDocument withLaunchAction() throws IOException {
        PDDocument doc = textReport(1, 5);
        PDActionLaunch launch = new PDActionLaunch();
        launch.getCOSObject().setString(COSName.F, "cmd.exe");
        doc.getDocumentCatalog().setOpenAction(launch);
        return doc;
    }

    /** JavaScript hidden in a page annotation's additional actions, not in the catalog. */
    static PDDocument withNestedJavaScript() throws IOException {
        PDDocument doc = textReport(1, 5);
        COSDictionary js = new COSDictionary();
        js.setItem(COSName.S, COSName.getPDFName("JavaScript"));
        js.setString(COSName.getPDFName("JS"), "this.exportDataObject();");
        COSDictionary aa = new COSDictionary();
        aa.setItem(COSName.getPDFName("O"), js);
        COSDictionary annot = new COSDictionary();
        annot.setItem(COSName.TYPE, COSName.ANNOT);
        annot.setItem(COSName.SUBTYPE, COSName.LINK);
        annot.setItem(COSName.getPDFName("AA"), aa);
        COSArray annots = new COSArray();
        annots.add(annot);
        doc.getPage(0).getCOSObject().setItem(COSName.ANNOTS, annots);
        return doc;
    }

    static PDDocument withEmbeddedFile() throws IOException {
        PDDocument doc = textReport(1, 5);
        PDEmbeddedFile ef = new PDEmbeddedFile(doc,
                new ByteArrayInputStream("MZ payload".getBytes(StandardCharsets.US_ASCII)));
        PDComplexFileSpecification spec = new PDComplexFileSpecification();
        spec.setFile("payload.exe");
        spec.setEmbeddedFile(ef);
        PDEmbeddedFilesNameTreeNode tree = new PDEmbeddedFilesNameTreeNode();
        tree.setNames(Map.of("payload.exe", spec));
        PDDocumentNameDictionary names = new PDDocumentNameDictionary(doc.getDocumentCatalog());
        names.setEmbeddedFiles(tree);
        doc.getDocumentCatalog().setNames(names);
        return doc;
    }

    static PDDocument encrypted() throws IOException {
        PDDocument doc = textReport(1, 5);
        StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-secret", "", new AccessPermission());
        policy.setEncryptionKeyLength(128);
        doc.protect(policy);
        return doc;
    }

    static Path malformed(Path file) throws IOException {
        Files.write(file, ("%PDF-1.7\n" + "x".repeat(2000) + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
        return file;
    }

    static List<String> lines(String text) {
        return text.lines().map(String::strip).filter(s -> !s.isEmpty()).toList();
    }
}
