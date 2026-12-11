def pom = new groovy.xml.XmlSlurper().parse(new File(basedir, 'effective-pom.xml'))
def p = pom.properties

assert p.'java.version'.text() == '21' : "Unexpected java.version: ${p.'java.version'.text()}"
assert (p.'coverage.line.minimum'.text() as BigDecimal) >= 0.90 : "coverage.line.minimum lowered to ${p.'coverage.line.minimum'.text()}"
assert (p.'coverage.branch.minimum'.text() as BigDecimal) >= 0.80 : "coverage.branch.minimum lowered to ${p.'coverage.branch.minimum'.text()}"
assert (p.'coverage.class.minimum'.text() as BigDecimal) >= 0.50 : "coverage.class.minimum lowered to ${p.'coverage.class.minimum'.text()}"
assert p.'japicmp.baseline'.text() ==~ /\d+\.\d+\.\d+/ : "japicmp.baseline must be a released version: ${p.'japicmp.baseline'.text()}"
assert p.'maven.compiler.failOnWarning'.text() == 'true' : "maven.compiler.failOnWarning was turned off"
assert !p.'mutation.targets'.text().trim().isEmpty() : "mutation.targets must not be empty"

def analyze = pom.build.plugins.plugin.find { it.artifactId.text() == 'maven-dependency-plugin' }
def ignored = analyze.executions.execution.configuration.ignoredUsedUndeclaredDependencies.'*'.size()
assert ignored <= 16 : "ignoredUsedUndeclaredDependencies grew to ${ignored}; review before raising the ceiling"
