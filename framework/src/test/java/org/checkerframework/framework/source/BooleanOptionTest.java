package org.checkerframework.framework.source;

import org.checkerframework.javacutil.UserError;
import org.junit.Assert;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/** Unit tests for {@link SourceChecker#getBooleanOption(String, boolean)}. */
public class BooleanOptionTest {

    /** The options of {@link #checker}. An option without a value is mapped to null. */
    private final Map<String, String> options = new HashMap<>();

    /** A checker that is not initialized, and has only the options in {@link #options}. */
    private final SourceChecker checker =
            new SourceChecker() {
                @Override
                public Map<String, String> getOptions() {
                    return options;
                }

                @Override
                protected SourceVisitor<?, ?> createSourceVisitor() {
                    throw new UnsupportedOperationException();
                }
            };

    /** An option that is not written has the default value. */
    @Test
    public void absent() {
        Assert.assertFalse(checker.getBooleanOption("opt"));
        Assert.assertFalse(checker.getBooleanOption("opt", false));
        Assert.assertTrue(checker.getBooleanOption("opt", true));
    }

    /** An option without a value is on, whatever the default is. */
    @Test
    public void on() {
        for (String value : new String[] {null, "true", "on"}) {
            options.put("opt", value);
            Assert.assertTrue(value, checker.getBooleanOption("opt"));
            Assert.assertTrue(value, checker.getBooleanOption("opt", false));
        }
    }

    /** An option can be turned off, whatever the default is. It still counts as written. */
    @Test
    public void off() {
        for (String value : new String[] {"false", "off"}) {
            options.put("opt", value);
            Assert.assertFalse(value, checker.getBooleanOption("opt"));
            Assert.assertFalse(value, checker.getBooleanOption("opt", true));
            Assert.assertTrue(value, checker.hasOption("opt"));
        }
    }

    /** Any other value is an error. Values are case-sensitive. */
    @Test
    public void invalid() {
        for (String value : new String[] {"flase", "TRUE", ""}) {
            options.put("opt", value);
            try {
                checker.getBooleanOption("opt");
            } catch (UserError e) {
                Assert.assertEquals(
                        "The value of the -Aopt option must be true, false, on, or off, but is \""
                                + value
                                + "\".",
                        e.getMessage());
                continue;
            }
            Assert.fail("No error for \"" + value + "\"");
        }
    }
}
