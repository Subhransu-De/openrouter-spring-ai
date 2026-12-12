def log = new File(basedir, 'build.log').text
assert log.contains('[StringSplitter]') : 'Error Prone did not report the warning-level StringSplitter check'
assert log.contains('warnings found and -Werror specified') : 'The Error Prone warning did not fail the build'
