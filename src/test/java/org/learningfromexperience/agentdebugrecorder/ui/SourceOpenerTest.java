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
}
