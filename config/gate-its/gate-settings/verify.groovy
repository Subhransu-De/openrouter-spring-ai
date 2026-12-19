def pom = new groovy.xml.XmlSlurper().parse(new File(basedir, 'effective-pom.xml'))
def p = pom.properties

assert p.'java.version'.text() == '17' : "Unexpected java.version: ${p.'java.version'.text()}"
assert (p.'coverage.line.minimum'.text() as BigDecimal) >= 0.90 : "coverage.line.minimum lowered to ${p.'coverage.line.minimum'.text()}"
assert (p.'coverage.branch.minimum'.text() as BigDecimal) >= 0.80 : "coverage.branch.minimum lowered to ${p.'coverage.branch.minimum'.text()}"
assert (p.'coverage.class.minimum'.text() as BigDecimal) >= 0.50 : "coverage.class.minimum lowered to ${p.'coverage.class.minimum'.text()}"
assert p.'japicmp.baseline'.text() ==~ /\d+\.\d+\.\d+/ : "japicmp.baseline must be a released version: ${p.'japicmp.baseline'.text()}"
assert p.'maven.compiler.failOnWarning'.text() == 'true' : "maven.compiler.failOnWarning was turned off"
assert !p.'mutation.targets'.text().trim().isEmpty() : "mutation.targets must not be empty"

def analyze = pom.build.plugins.plugin.find { it.artifactId.text() == 'maven-dependency-plugin' }
def actualIgnores = analyze.executions.execution.configuration.ignoredUsedUndeclaredDependencies.'*'.collect { it.text().trim() } as Set
def allowedIgnores = [
    'org.springframework*',
    'io.projectreactor',
    'org.reactivestreams',
    'tools.jackson.core',
    'com.fasterxml.jackson.core:jackson-annotations',
    'io.micrometer:micrometer-observation',
    'commons-logging',
    'org.assertj:assertj-core',
    'org.hamcrest:hamcrest',
    'org.junit.jupiter:junit-jupiter-api',
    'org.junit.jupiter:junit-jupiter-params',
    'org.mockito:mockito-core',
    'com.tngtech.archunit:archunit',
    'com.tngtech.archunit:archunit-junit5-api',
    'ch.qos.logback:logback-core',
    'org.slf4j:slf4j-api',
] as Set
def unexpectedIgnores = actualIgnores - allowedIgnores
assert unexpectedIgnores.isEmpty() : "Unexpected ignoredUsedUndeclaredDependencies entries: ${unexpectedIgnores}"
