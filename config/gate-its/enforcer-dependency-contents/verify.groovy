def log = new File(basedir, 'build.log').text
for (rule in ['EnforceBytecodeVersion', 'BanDuplicateClasses']) {
    assert log.contains("${rule} failed") : "enforcer rule ${rule} did not fail"
}
assert log.contains('org/hamcrest/Matcher.class') : 'banDuplicateClasses did not name the duplicate class'
