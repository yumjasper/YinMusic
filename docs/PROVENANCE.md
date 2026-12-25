# Code provenance and distribution

YinMusic 2.5.12 builds from the approved YinMusic 2.5.11 (Android code40) source baseline. The approved product uses Olbyine Music 04cb584cf2fc4df8d592bdd91523a35f4651a37e (AGPL-3.0) for the Compose UI, including its original playback sheet and animation; YinMusic integrates its existing native service and application functions. This combined work is distributed under AGPL-3.0 at the copyright holder's direction.

The new version removes embedded service/account credentials and uses explicit user configuration; it introduces verified GitHub release updates. No service credentials or signing keys are present in the public source or application. The same existing APK signing certificate is used for compatible Android update installation.

Original authors, upstream source identifiers and license notices are retained. The source origins inventory records hashes at the upstream import, not signed binary hashes or the current modified content. Upstream components are provided locally where needed to build the actual shipped version, including embedded AMLL web resources' corresponding source. Maven dependencies use the declared pinned upstream versions.

Build/candidate outputs, user data, local configuration, historic test packages and private signing material are deliberately not part of this repository.

The original optional React Bits-derived visual interaction expressions (Commons Clause) were removed and independently replaced with ordinary Compose components; the original business callbacks and core Olbyine playback sheet/gesture and Kyant glass shader paths remain. The prior design inspiration is attributed without redistributing its restricted ports.

YinMusic 2.5.13 (Android code42): the copyright holder separately authorized publishing the fixed service endpoint only. No default username, password or shared authentication token was restored. The same default is materialized as a local preference only when absent, preserving existing explicitly saved endpoints, valid login state and user media data.
