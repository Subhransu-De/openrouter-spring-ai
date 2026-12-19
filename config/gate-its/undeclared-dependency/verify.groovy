def log = new File(basedir, 'build.log').text
def undeclared = log.indexOf('Used undeclared dependencies found:')
def unused = log.indexOf('Unused declared dependencies found:')
assert undeclared >= 0 && log.indexOf('org.apache.httpcomponents.core5:httpcore5', undeclared) > undeclared : 'dependency:analyze did not report the transitive httpcore5 use'
def testOnly = log.indexOf('Non-test scoped test only dependencies found:')
assert testOnly >= 0 && log.indexOf('org.assertj:assertj-core', testOnly) > testOnly : 'dependency:analyze did not report the compile-scoped test library'
assert unused >= 0 && log.indexOf('org.apache.commons:commons-lang3', unused) > unused : 'dependency:analyze did not report the unused commons-lang3'
