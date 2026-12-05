package io.github.pharaphara.lbc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.pharaphara.lbc.config.Home;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** LBC, le bon container. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class LbcApplication {

    /** The one file a desktop install has for its settings. */
    public static final String SETTINGS = "settings.yaml";

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(LbcApplication.class);
        app.setDefaultProperties(settingsFile());
        app.run(arguments(args));
    }

    /**
     * Where a desktop install keeps its settings, since it has no compose file.
     *
     * <p>A container is told everything by environment, which is the natural way to
     * configure a container and no way at all to configure an application somebody
     * double clicks. Setting an environment variable for a Finder launched app is a
     * genuinely bad experience, so there is a file instead, and it sits next to the
     * profile and the searches because that is already where this application keeps
     * what belongs to it.
     *
     * <p>Optional, so nothing breaks when it is absent, which is every container and
     * every fresh install. And it is a default property, which means an environment
     * variable still wins over it: the file is for what you want every time, the
     * variable for the one time you want something else.
     */
    static Map<String, Object> settingsFile() {
        return Map.of("spring.config.import", "optional:file:" + Home.dir(SETTINGS));
    }

    /**
     * Turn --stdio into what it means.
     *
     * <p>Two ways to be talked to, and they suit different places. A long running
     * server on a port is what a container wants: the browser and its profile stay
     * warm between calls, and several clients can share them. Standard input is what
     * a desktop wants: the client starts the program itself, so there is nothing to
     * launch first and nothing left running afterwards.
     *
     * <p>The long form of this is three properties, and a person configuring a
     * client should not have to know any of them.
     *
     * <p>The log file comes along with it, and that is not a detail: over standard
     * input, every byte written to standard output has to be protocol. A log line
     * landing there is not noise, it is a parse error at the other end, so the log
     * goes to a file and the banner goes to standard error, which clients show.
     */
    static String[] arguments(String[] args) {
        List<String> out = new ArrayList<>(List.of(args));
        if (!out.remove("--stdio")) {
            return args;
        }
        out.add("--spring.profiles.active=stdio");
        if (out.stream().noneMatch(a -> a.startsWith("--logging.file.name="))) {
            out.add("--logging.file.name=" + Home.dir("lbc.log"));
        }
        return out.toArray(String[]::new);
    }
}
