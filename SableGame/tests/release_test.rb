require_relative "../fastlane/release"

def reject(settings)
  SableRelease.settings(settings)
rescue RuntimeError
  return
else
  abort "Unexpectedly accepted invalid input: #{settings.keys}"
end

internal = SableRelease.settings({})
abort "Internal distribution must be the default" if internal.fetch(:external)
abort "Missing automatic build" unless internal.fetch(:build).match?(/\A\d+\z/)
public_build = {
  "DISTRIBUTION" => "public", "VERSION_NUMBER" => "1.2.3", "BUILD_NUMBER" => "42",
  "EXTERNAL_TESTING_GROUP" => "Beta", "CHANGELOG" => "Verify multiplayer"
}
result = SableRelease.settings(public_build)
abort "Incorrect external group" unless result[:external] && result[:group] == "Beta"
abort "Version mismatch" unless result[:version] == "1.2.3" && result[:build] == "42"
reject("DISTRIBUTION" => "external")
reject("VERSION_NUMBER" => "2.4-nightly")
reject("BUILD_NUMBER" => "0")
reject("BUILD_NUMBER" => "12345")
reject(public_build.merge("CHANGELOG" => " "))
reject(public_build.merge("EXTERNAL_TESTING_GROUP" => ""))
puts "Release validation passed"
