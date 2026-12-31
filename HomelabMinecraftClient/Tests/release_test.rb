require_relative "../fastlane/release"

def reject(settings)
  HomelabRelease.settings(settings)
rescue RuntimeError
  return
else
  abort "Unexpectedly accepted invalid input: #{settings.keys}"
end

internal = HomelabRelease.settings({})
abort "Internal distribution must be the default" if internal.fetch(:external)
abort "Missing automatic build" unless internal.fetch(:build).match?(/\A\d+\z/)
public_build = {
  "DISTRIBUTION" => "public", "VERSION_NUMBER" => "1.2.3", "BUILD_NUMBER" => "42",
  "EXTERNAL_TESTING_GROUP" => "Beta", "CHANGELOG" => "Verify multiplayer"
}
result = HomelabRelease.settings(public_build)
abort "Incorrect external group" unless result[:external] && result[:group] == "Beta"
abort "Version mismatch" unless result[:version] == "1.2.3" && result[:build] == "42"
reject("DISTRIBUTION" => "external")
reject("VERSION_NUMBER" => "2.4-nightly")
reject("BUILD_NUMBER" => "0")
reject("BUILD_NUMBER" => "12345")
reject(public_build.merge("CHANGELOG" => " "))
reject(public_build.merge("EXTERNAL_TESTING_GROUP" => ""))
puts "Release validation passed"

project = File.expand_path("../../HomelabMinecraftClient.xcodeproj", __dir__)
settings = File.read(File.join(project, "project.pbxproj"))
ids = settings.scan(/PRODUCT_BUNDLE_IDENTIFIER = ([^;]+);/).flatten
abort "Debug / Release bundle ID mismatch" unless ids == [HomelabRelease::APP_IDENTIFIER] * 2
scheme = File.read(File.join(project, "xcshareddata/xcschemes/HomelabMinecraftClient.xcscheme"))
abort "Missing shared app scheme" unless scheme.include?('BuildableName = "HomelabMinecraftClient.app"')
puts "HomelabMinecraftClient scheme and bundle ID passed"

require "open3"
info = File.expand_path("../Resources/Info.plist", __dir__)
{
  "ITSAppUsesNonExemptEncryption" => ["bool", "false"],
  "LSApplicationCategoryType" => ["string", "public.app-category.games"],
  "LSSupportsGameMode" => ["bool", "true"],
  "GCSupportsGameMode" => ["bool", "true"]
}.each do |key, (type, expected)|
  value, status = Open3.capture2("plutil", "-extract", key, "raw", "-expect", type, "-o", "-", info)
  abort "Check #{key} in the release plist" unless status.success? && value.strip == expected
end
puts "TestFlight encryption declaration and Game Mode passed"
