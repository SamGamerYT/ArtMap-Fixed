package me.Fupery.ArtMap.Utils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

public class LangYamlTest {

    @Test
    public void test_main_lang_yml_has_no_duplicate_keys() throws IOException {
        loadYaml(Paths.get("src/main/resources/lang.yml"));
    }

    @Test
    public void test_test_lang_yml_has_no_duplicate_keys() throws IOException {
        loadYaml(Paths.get("src/test/resources/lang.yml"));
    }

    private void loadYaml(Path path) throws IOException {
        LoaderOptions loaderOptions = new LoaderOptions();
        loaderOptions.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new SafeConstructor(loaderOptions));
        try (InputStream inputStream = Files.newInputStream(path)) {
            yaml.load(inputStream);
        }
    }

    @Test
    public void test_duplicate_keys_are_rejected() {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        org.junit.Assert.assertThrows(org.yaml.snakeyaml.constructor.DuplicateKeyException.class,
                () -> new Yaml(new SafeConstructor(options)).load("key: first\nkey: second\n"));
    }
}
