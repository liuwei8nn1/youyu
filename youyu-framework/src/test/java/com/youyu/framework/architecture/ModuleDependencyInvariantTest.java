package com.youyu.framework.architecture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模块依赖不变量：直接读各模块的 {@code pom.xml}，不依赖 classpath。
 * <p>
 * ArchUnit 只能看到当前模块的类路径，跨模块的「谁能依赖谁」必须回到构建文件里看。
 * 上面两条规则一旦被破坏，编译期不会报错，但服务边界已经漏了。
 */
class ModuleDependencyInvariantTest {

    @Test
    @DisplayName("*-api 只允许依赖 youyu-common")
    void apiModulesOnlyDependOnCommon() throws Exception {
        List<Path> poms = pomsOfModulesEndingWith("-api");
        assertFalse(poms.isEmpty(), "没有找到任何 *-api/pom.xml，仓库根定位可能失败");

        List<String> violations = new ArrayList<>();
        for (Path pom : poms) {
            for (String artifact : youyuDirectDependencies(pom)) {
                if (!"youyu-common".equals(artifact)) {
                    violations.add(relativeToRoot(pom) + " -> " + artifact);
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "*-api 模块只允许依赖 youyu-common，发现违规：\n" + String.join("\n", violations));
    }

    @Test
    @DisplayName("*-impl 模块之间不得互相依赖")
    void implModulesDoNotDependOnEachOther() throws Exception {
        List<Path> poms = pomsOfModulesEndingWith("-impl");
        assertFalse(poms.isEmpty(), "没有找到任何 *-impl/pom.xml，仓库根定位可能失败");

        List<String> violations = new ArrayList<>();
        for (Path pom : poms) {
            for (String artifact : youyuDirectDependencies(pom)) {
                if (artifact.endsWith("-impl")) {
                    violations.add(relativeToRoot(pom) + " -> " + artifact);
                }
            }
        }

        assertTrue(violations.isEmpty(),
                "*-impl 模块不得互相依赖（服务间调用只能走 api/sdk），发现违规：\n"
                        + String.join("\n", violations));
    }

    /**
     * 收集某个 pom 的 {@code <dependencies>} 下所有 {@code com.youyu} 依赖的 artifactId。
     * <p>
     * 只看 project 的直接 dependencies，不看 parent / dependencyManagement / 插件依赖。
     */
    private static List<String> youyuDirectDependencies(Path pom) throws Exception {
        Element project = parse(pom).getDocumentElement();
        List<String> artifacts = new ArrayList<>();
        for (Node child = project.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element dependencies) || !"dependencies".equals(dependencies.getTagName())) {
                continue;
            }
            for (Node node = dependencies.getFirstChild(); node != null; node = node.getNextSibling()) {
                if (!(node instanceof Element dependency) || !"dependency".equals(dependency.getTagName())) {
                    continue;
                }
                if ("com.youyu".equals(childText(dependency, "groupId"))) {
                    artifacts.add(childText(dependency, "artifactId"));
                }
            }
        }
        return artifacts;
    }

    private static List<Path> pomsOfModulesEndingWith(String suffix) throws IOException {
        Path root = repositoryRoot();
        try (Stream<Path> paths = Files.walk(root)) {
            return paths
                    .filter(path -> path.getFileName().toString().equals("pom.xml"))
                    .filter(path -> !isUnderTarget(path))
                    .filter(path -> path.getParent().getFileName().toString().endsWith(suffix))
                    .sorted()
                    .toList();
        }
    }

    private static boolean isUnderTarget(Path path) {
        for (Path segment : path) {
            if ("target".equals(segment.toString())) {
                return true;
            }
        }
        return false;
    }

    private static String relativeToRoot(Path pom) {
        return repositoryRoot().relativize(pom).toString().replace('\\', '/');
    }

    /**
     * 向上找到带 {@code <modules>} 的聚合 pom 所在目录。
     * <p>
     * surefire 的工作目录是当前模块目录，所以不能写死相对层级。
     */
    private static Path repositoryRoot() {
        Path current = Paths.get("").toAbsolutePath();
        while (current != null) {
            Path pom = current.resolve("pom.xml");
            if (Files.exists(pom) && hasModules(pom)) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("未找到仓库根 pom.xml（带 <modules> 的聚合工程）");
    }

    private static boolean hasModules(Path pom) {
        try {
            return parse(pom).getDocumentElement().getElementsByTagName("modules").getLength() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static Document parse(Path pom) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(pom.toFile());
    }

    private static String childText(Element parent, String tag) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && tag.equals(element.getTagName())) {
                return element.getTextContent().trim();
            }
        }
        return "";
    }
}
