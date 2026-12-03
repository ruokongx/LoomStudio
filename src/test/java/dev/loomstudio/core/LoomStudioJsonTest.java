package dev.loomstudio.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.loomstudio.core.parser.BannerParser;
import dev.loomstudio.core.parser.ParseResult;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LoomStudioJsonTest {

    @TempDir
    Path temp;

    @Test
    void roundTripsProjectAndSingleBannerWithoutLosingGrid() throws Exception {
        BannerDesign design = new BannerDesign(BannerColor.WHITE,
            List.of(new PatternLayer(1, BannerColor.RED)));
        BannerProject project = new BannerProject("工程", 2, 3,
            Map.of(new BannerProject.Cell(0, 1), design));

        BannerLibrary library = new BannerLibrary(temp.resolve("library.json"));
        library.add("单旗", design);
        library.addProject("工程", project);

        String json = LoomStudioJson.write(library.entries());
        assertTrue(json.contains("\"format\""));
        assertTrue(json.contains("\"loomstudio\""));

        ParseResult result = new BannerParser().parse(json);
        assertEquals(1, result.projects().size());
        assertEquals(1, result.namedDesigns().size());
        assertEquals("工程", result.projects().get(0).name());
        assertEquals(2, result.projects().get(0).rows());
        assertEquals(3, result.projects().get(0).cols());
        assertEquals(design, result.projects().get(0).designAt(0, 1));
        assertEquals("单旗", result.namedDesigns().get(0).name());
        assertEquals(design, result.namedDesigns().get(0).design());
        assertTrue(result.warnings().isEmpty());
    }
}
