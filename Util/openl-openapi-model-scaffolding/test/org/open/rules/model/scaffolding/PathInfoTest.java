package org.open.rules.model.scaffolding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import org.openl.rules.model.scaffolding.PathInfo;
import org.openl.rules.model.scaffolding.TypeInfo;

class PathInfoTest {

    private static final String APPLICATION_JSON = "application/json";
    private static final String TEXT_PLAIN = "text/plain";
    private static final String TEXT_JAVASCRIPT = "text/javascript";

    @Test
    void testPathInfoCreation() {
        var xyzPath = info("/x/y/z", "xyz", PathInfo.Operation.POST, Double.class, APPLICATION_JSON, TEXT_PLAIN);
        var xyzPathText = info("/x/y/z", "xyz", PathInfo.Operation.POST, Double.class, TEXT_PLAIN, TEXT_PLAIN);
        var xyzPathJSON = info("/x/y/z", "xyz", PathInfo.Operation.POST, Double.class, APPLICATION_JSON, APPLICATION_JSON);
        var oneMoreXyzPath = info("/x/y/z", "xyz", PathInfo.Operation.POST, Double.class, APPLICATION_JSON, TEXT_PLAIN);
        var xyzStringPath = info("/x/y/z", "xyz", PathInfo.Operation.POST, String.class, APPLICATION_JSON, TEXT_PLAIN);
        var xyFormattedPath = info("/x/y/z", "xy", PathInfo.Operation.POST, Double.class, TEXT_JAVASCRIPT, TEXT_PLAIN);
        var xyOriginalPath = info("/x/y", "xyz", PathInfo.Operation.POST, Double.class, TEXT_JAVASCRIPT, TEXT_JAVASCRIPT);
        var xyzPUT = info("/x/y/z", "xyz", PathInfo.Operation.PUT, Double.class, TEXT_PLAIN, APPLICATION_JSON);

        assertEquals(xyzPath, oneMoreXyzPath);
        assertEquals(xyzPath.hashCode(), oneMoreXyzPath.hashCode());
        assertNotEquals(xyzPath, new Object());

        assertNotEquals(xyzPath, xyzPathText);
        assertNotEquals(xyzPath, xyzPathJSON);

        assertNotEquals(xyzPath, xyzStringPath);
        assertNotEquals(xyzPath.hashCode(), xyzStringPath.hashCode());

        assertNotEquals(xyzPath, xyFormattedPath);
        assertNotEquals(xyzPath.hashCode(), xyFormattedPath.hashCode());

        assertNotEquals(xyzPath, xyOriginalPath);
        assertNotEquals(xyzPath.hashCode(), xyOriginalPath.hashCode());

        assertNotEquals(xyzPath, xyzPUT);
        assertNotEquals(xyzPath.hashCode(), xyzPUT.hashCode());

        var bankRatingPath = new PathInfo();
        bankRatingPath.setOriginalPath("/bankRating");
        bankRatingPath.setFormattedPath("bankRating");
        bankRatingPath.setOperation(PathInfo.Operation.POST);
        bankRatingPath.setReturnType(new TypeInfo(Double.class));
        bankRatingPath.setProduces(APPLICATION_JSON);
        bankRatingPath.setConsumes(TEXT_PLAIN);

        assertEquals("/bankRating", bankRatingPath.getOriginalPath());
        assertEquals("bankRating", bankRatingPath.getFormattedPath());
        assertEquals(PathInfo.Operation.POST, bankRatingPath.getOperation());
        assertEquals("Double", bankRatingPath.getReturnType().getSimpleName());
        assertEquals(APPLICATION_JSON, bankRatingPath.getProduces());
        assertEquals(TEXT_PLAIN, bankRatingPath.getConsumes());
    }

    private static PathInfo info(String path,
                                 String formatted,
                                 PathInfo.Operation operation,
                                 Class<?> type,
                                 String consumes,
                                 String produces) {
        return new PathInfo(path, formatted, operation, new TypeInfo(type), consumes, produces);
    }
}
