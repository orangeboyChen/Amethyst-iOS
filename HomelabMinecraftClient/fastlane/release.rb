# Shared validation for local builds and workflow_dispatch.
module HomelabRelease
  APP_IDENTIFIER = "com.nowcent.homelab.minecraftclient".freeze

  def self.settings(env)
    version = env.fetch("VERSION_NUMBER", "").strip
    version = "1.0.0" if version.empty?
    build = env.fetch("BUILD_NUMBER", "").strip
    build = "1" if build.empty?
    distribution = env.fetch("DISTRIBUTION", "internal")
    group = env.fetch("EXTERNAL_TESTING_GROUP", "Public").strip
    notes = env.fetch("CHANGELOG", "").strip
    raise "Invalid version_number" unless version.match?(/\A\d+(?:\.\d+){1,2}\z/)
    raise "Invalid build_number" unless build.match?(/\A[1-9]\d*\z/)
    raise "Build number must be at most four digits" if build.length > 4
    raise "Expected internal or public" unless %w[internal public].include?(distribution)
    if distribution == "public"
      raise "Provide an external TestFlight group" if group.empty?
      raise "Provide What to Test notes" if notes.empty?
    end
    { version: version, build: build, external: distribution == "public", group: group, notes: notes }
  end
end
