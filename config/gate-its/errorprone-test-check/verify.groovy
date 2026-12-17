def log = new File(basedir, 'build.log').text
assert log.contains('[SelfAssertion]') : 'Error Prone did not report the SelfAssertion test check'
assert log.contains('SelfTests.java') : 'The SelfAssertion finding did not come from the test sources'
assert log.contains('default-testCompile') : 'The failure did not come from test compilation'
