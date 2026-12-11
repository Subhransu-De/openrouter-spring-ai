def log = new File(basedir, 'build.log').text
assert log.contains('METHOD_REMOVED') : 'japicmp did not fail on the removed public method'
