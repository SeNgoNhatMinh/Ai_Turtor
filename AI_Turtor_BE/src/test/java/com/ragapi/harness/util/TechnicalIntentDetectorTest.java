package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TechnicalIntentDetectorTest {

    private static boolean code(String text) {
        return TechnicalIntentDetector.containsCodeSyntax(TechnicalIntentDetector.normalize(text));
    }

    @Test
    void pastedJspxIsCode() {
        assertTrue(code("""
                code này đúng chưa và nó xuất ra màn hình là gì ?
                <jsp:root xmlns:jsp="http://java.sun.com/JSP/Page" version="2.0">
                <jsp:directive.page language="java" contentType="text/html; charset=UTF-8"/>
                <jsp:scriptlet>counter++;</jsp:scriptlet>
                </jsp:root>
                """));
    }

    @Test
    void wrappedJspxTagsAcrossLinesAreStillCode() {
        assertTrue(code("""
                code này đúng chưa?
                <
                jsp:root xmlns:jsp="http://java.sun.com/JSP/Page" version="2.0">
                <jsp:scriptlet>counter++;</jsp:scriptlet>
                </jsp:root>
                """));
    }

    @Test
    void htmlPasteIsCode() {
        assertTrue(code("đoạn này đúng chưa?\n<html><head><title>hi</title></head><body><p>hello</p></body></html>"));
    }

    @Test
    void javaSourceIsCode() {
        assertTrue(code("public class Demo { public static void main(String[] args) { System.out.println(arr[5]); } }"));
    }

    @Test
    void conceptQuestionsAreNotCode() {
        assertFalse(code("Thẻ <jsp:include> dùng khi nào?"));
        assertFalse(code("Servlet là gì?"));
        assertFalse(code("Vòng đời của Servlet gồm các hàm nào (init, service, destroy)?"));
    }
}
