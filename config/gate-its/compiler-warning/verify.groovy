def log = new File(basedir, 'build.log').text
assert log.contains('found raw type: java.util.List') : 'javac did not report the raw type'
assert log.contains('warnings found and -Werror specified') : 'The javac warning did not fail the build'
