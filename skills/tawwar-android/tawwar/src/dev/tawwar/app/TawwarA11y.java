package dev.tawwar.app;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Does nothing by itself. While it is switched on, browsers such as Chrome expose their web
 * pages to accessibility, so Claude's helper can read and press page elements by name.
 */
public class TawwarA11y extends AccessibilityService {
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}
}
