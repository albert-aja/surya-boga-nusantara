package com.sbn.packaging;

/** The EAN-13 check shared by the submit rule and the proof: exactly 13 digits with a valid GS1 check digit. */
final class Ean13 {

    private Ean13() { }

    static boolean isValid(String gtin) {
        if (gtin == null || !gtin.matches("\\d{13}")) return false;
        int sum = 0;
        for (int i = 0; i < 12; i++) sum += (gtin.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        return (10 - (sum % 10)) % 10 == gtin.charAt(12) - '0';
    }
}
