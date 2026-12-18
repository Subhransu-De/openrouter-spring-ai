def log = new File(basedir, 'build.log').text
assert log.contains('Defaults.java:12: Prefer java.util.Map.of()') : 'Modernizer did not report the Java 17 replacement for Collections.emptyMap()'
assert log.contains('modernizer (modernizer-java)') && log.contains('Found 1 violations') : 'The modernizer-java execution did not fail the build'
