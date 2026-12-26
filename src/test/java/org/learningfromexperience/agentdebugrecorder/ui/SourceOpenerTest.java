package org.learningfromexperience.agentdebugrecorder.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 0.5.8 (Ayan, 20 Dec 2026): a pause's Class.method:line opens the class's file. */
class SourceOpenerTest {

    @Test
    @DisplayName("U-106: a pause's class gives its file: package as folders, top-level class as the file name (inner classes and spaces dropped)")
    void classFile() {
        assertEquals("com/shopflow/order/OrderService.java", SourceOpener.classFile("com.shopflow.order.OrderService"));
        assertEquals("com/shopflow/order/OrderService.java", SourceOpener.classFile(" com.shopflow.order.OrderService$Line "));
        assertEquals("OrderService.java", SourceOpener.classFile("OrderService"));
    }

    @Test
    @DisplayName("U-112 (REC-236): a method or field the agent named opens at the line that declares it, not at a call, a return or a comment; the file's start when none is found")
    void declarationLine() {
        String text = """
                package demo;
                // priceOf( is described here
                public class PriceCalculator {
                    private static final Map<String, BigDecimal> ACTIVE = new HashMap<>();
                    BigDecimal memberPrice(BigDecimal list) {
                        return priceOf(list);
                    }
                    @Override public BigDecimal priceOf(BigDecimal list) {
                        BigDecimal rate = bestRate(list);
                        return new BigDecimal(1);
                    }
                }
                """;
        assertEquals(8, SourceOpener.declarationLine(text, "priceOf"));
        assertEquals(5, SourceOpener.declarationLine(text, "memberPrice"));
        assertEquals(4, SourceOpener.declarationLine(text, "ACTIVE"), "a field");
        assertEquals(1, SourceOpener.declarationLine(text, "bestRate"), "only called here");
        assertEquals(8, SourceOpener.declarationLine(text.replace("\n", "\r\n"), "priceOf"), "Windows line endings");
    }
}
