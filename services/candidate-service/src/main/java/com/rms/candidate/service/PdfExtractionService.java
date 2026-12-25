package com.rms.candidate.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;
import java.text.Normalizer;

public final class PdfExtractionService {
    private static final int MAX_PAGES = 30;
    private static final int MAX_TEXT_LENGTH = 20_000;

    private PdfExtractionService() {}

    public static String extractText(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setEndPage(Math.min(document.getNumberOfPages(), MAX_PAGES));
            String text = Normalizer.normalize(stripper.getText(document), Normalizer.Form.NFC)
                    .replaceAll("[\\p{Cc}&&[^\\r\\n\\t]]", " ")
                    .replaceAll("[^\\S\\r\\n]+", " ")
                    .replaceAll("\\R+", "\n").strip();
            if (text.length() > MAX_TEXT_LENGTH) {
                text = text.substring(0, MAX_TEXT_LENGTH).strip();
            }
            return text.codePoints().anyMatch(Character::isLetter) ? text : "";
        }
    }
}
