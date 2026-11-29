package dev.clearsight.service.impl;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * One letter page of Helvetica text. No images, no second page.
 */
public final class EvidencePdf {

    private EvidencePdf() {
    }

    public static byte[] onePage(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("pdf lines");
        }
        StringBuilder drawing = new StringBuilder();
        drawing.append("BT\n/F1 18 Tf\n72 740 Td\n(").append(escape(lines.get(0))).append(") Tj\n");
        drawing.append("/F1 12 Tf\n");
        for (int i = 1; i < lines.size(); i++) {
            drawing.append("0 -20 Td\n(").append(escape(lines.get(i))).append(") Tj\n");
        }
        drawing.append("ET\n");
        byte[] stream = drawing.toString().getBytes(StandardCharsets.US_ASCII);
        byte[] content = ("<< /Length " + stream.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream pageStream = new ByteArrayOutputStream();
        pageStream.writeBytes(content);
        pageStream.writeBytes(stream);
        pageStream.writeBytes("endstream".getBytes(StandardCharsets.US_ASCII));

        List<byte[]> objects = List.of(
                "<< /Type /Catalog /Pages 2 0 R >>".getBytes(StandardCharsets.US_ASCII),
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>".getBytes(StandardCharsets.US_ASCII),
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>"
                        .getBytes(StandardCharsets.US_ASCII),
                pageStream.toByteArray(),
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".getBytes(StandardCharsets.US_ASCII));
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));
            List<Integer> offsets = new ArrayList<>();
            for (int i = 0; i < objects.size(); i++) {
                offsets.add(out.size());
                out.write((i + 1 + " 0 obj\n").getBytes(StandardCharsets.US_ASCII));
                out.write(objects.get(i));
                out.write("\nendobj\n".getBytes(StandardCharsets.US_ASCII));
            }
            int xref = out.size();
            out.write(("xref\n0 " + (objects.size() + 1) + "\n").getBytes(StandardCharsets.US_ASCII));
            out.write("0000000000 65535 f \n".getBytes(StandardCharsets.US_ASCII));
            for (int offset : offsets) {
                out.write(String.format("%010d 00000 n \n", offset).getBytes(StandardCharsets.US_ASCII));
            }
            out.write(("trailer << /Size " + (objects.size() + 1) + " /Root 1 0 R >>\n").getBytes(StandardCharsets.US_ASCII));
            out.write(("startxref\n" + xref + "\n%%EOF\n").getBytes(StandardCharsets.US_ASCII));
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("evidence pdf failed");
        }
    }

    static String escape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '\\' || ch == '(' || ch == ')') {
                escaped.append('\\');
            }
            if (ch >= 32 && ch < 127) {
                escaped.append(ch);
            }
        }
        return escaped.toString();
    }
}
