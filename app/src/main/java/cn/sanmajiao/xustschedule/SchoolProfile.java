package cn.sanmajiao.xustschedule;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** School-specific calendar and import configuration. The timetable model is independent of the portal. */
interface SchoolProfile {
    SchoolProfile DEFAULT = new XustSchoolProfile();

    String id();
    String displayName();
    ZoneId zone();
    LocalDate suggestedStart(String termId);
    List<PeriodPreset> periodPresets();
    Portal portal();

    default String[] defaultPeriodTimes() {
        return periodPresets().get(0).times();
    }

    default String defaultPeriodTimesLabel() {
        return periodPresets().get(0).label();
    }

    final class PeriodPreset {
        private final String label;
        private final String[] times;

        PeriodPreset(String label, String... times) {
            this.label = label;
            this.times = times.clone();
        }

        String label() { return label; }
        String[] times() { return times.clone(); }
    }

    final class Portal {
        final String primaryUrl;
        final String mobileCasUrl;
        final String teachingPortalUrl;
        final String legacyTeachingPortalUrl;
        final String shortcutAsset;
        final String directTimetableUrl;
        final String directLoginPath;
        final String instructions;
        final String loginInstructions;
        /** JavaScript asset returning the array of candidate objects accepted by Importer.json. */
        final String extractorAsset;
        private final String campusDomain;
        private final String loginHost;
        private final String campusServiceHost;

        Portal(String primaryUrl, String mobileCasUrl, String campusDomain, String loginHost, String teachingPortalUrl,
                String legacyTeachingPortalUrl, String shortcutAsset, String campusServiceHost, String directTimetableUrl,
                String directLoginPath, String extractorAsset, String instructions, String loginInstructions) {
            this.primaryUrl = primaryUrl;
            this.mobileCasUrl = mobileCasUrl;
            this.teachingPortalUrl = teachingPortalUrl;
            this.legacyTeachingPortalUrl = legacyTeachingPortalUrl;
            this.shortcutAsset = shortcutAsset;
            this.directTimetableUrl = directTimetableUrl;
            this.directLoginPath = directLoginPath;
            this.campusDomain = campusDomain;
            this.loginHost = loginHost;
            this.campusServiceHost = campusServiceHost;
            this.extractorAsset = extractorAsset;
            this.instructions = instructions;
            this.loginInstructions = loginInstructions;
        }

        // The school-specific cleartext route requires a separate opt-in in PortalActivity.
        String directHost(String value) {
            return cleartextHost(value, directTimetableUrl, "/jwglxt/");
        }

        String teachingHttpHost(String value) {
            return cleartextHost(value, legacyTeachingPortalUrl, "/app.php/portal_v3/", "/auth/oauth/", "/auth/cas/");
        }

        String httpHost(String value) {
            String teaching = teachingHttpHost(value);
            return teaching == null ? directHost(value) : teaching;
        }

        private String cleartextHost(String value, String configured, String... pathPrefixes) {
            if (value == null || configured == null) return null;
            try {
                URI url = new URI(value);
                URI endpoint = URI.create(configured);
                String path = url.getRawPath();
                if (!"http".equalsIgnoreCase(url.getScheme()) || url.getHost() == null
                        || !url.getHost().equalsIgnoreCase(endpoint.getHost()) || url.getUserInfo() != null
                        || (url.getPort() != -1 && url.getPort() != 80)
                        || path == null || path.contains("%") || Arrays.stream(pathPrefixes).noneMatch(path::startsWith)
                        || !path.equals(url.normalize().getRawPath())) return null;
                return url.getHost();
            } catch (URISyntaxException invalidUrl) {
                return null;
            }
        }

        String navigationHost(String value, boolean cleartextAccepted) {
            String https = allowedHost(value);
            return https != null || !cleartextAccepted ? https : httpHost(value);
        }

        boolean isTeachingPage(String value) {
            String https = allowedHost(value);
            String http = teachingHttpHost(value);
            if (https == null && http == null) return false;
            String path = URI.create(value).getRawPath();
            String home = "/app.php/portal_v3/home";
            if (http != null || (https != null && https.equals(allowedHost(teachingPortalUrl)))) {
                return path.equals(home) || path.equals(home + "/");
            }
            return isWebVpn(value) && path.startsWith("/webvpn/")
                    && (path.endsWith(home) || path.endsWith(home + "/"));
        }

        boolean isWebVpn(String value) {
            String https = allowedHost(value);
            return https != null && https.equals(allowedHost(primaryUrl));
        }

        boolean isCampusPage(String value) {
            return isWebVpn(value) || (campusServiceHost != null && campusServiceHost.equals(allowedHost(value)));
        }

        boolean isTimetablePage(String value) {
            if (navigationHost(value, true) == null) return false;
            String path = URI.create(value).getRawPath();
            return path.startsWith("/jwglxt/kbcx/")
                    || (isWebVpn(value) && path.startsWith("/webvpn/") && path.contains("/jwglxt/kbcx/"));
        }

        boolean canReadExams(String value, boolean cleartextAccepted) {
            if (navigationHost(value, cleartextAccepted) == null || isLoginPage(value)) return false;
            if (isTeachingPage(value)) return true;
            String path = URI.create(value).getRawPath();
            return path != null && (path.startsWith("/jwglxt/")
                || (isWebVpn(value) && path.startsWith("/webvpn/") && path.contains("/jwglxt/")));
        }

        boolean canReadTimetable(String value, boolean cleartextAccepted) {
            String host = navigationHost(value, cleartextAccepted);
            if (host == null || isLoginPage(value) || isTeachingPage(value)) return false;
            URI url = URI.create(value);
            String path = url.getRawPath();
            if (path == null || !path.equals(url.normalize().getRawPath())) return false;
            if (path.startsWith("/jwglxt/kbcx/")) return true;

            // WebVPN can put an authenticated resource under its own HTTPS origin.
            // The extractor still requires a timetable path or a visible personal timetable heading.
            return (isWebVpn(value) && path.startsWith("/webvpn/")) || host.equals(campusServiceHost);
        }

        boolean isDirectLogin(String value) {
            return directLoginPath != null && directHost(value) != null
                    && directLoginPath.equals(URI.create(value).getRawPath());
        }

        boolean isDirectTimetable(String value) {
            if (directHost(value) == null) return false;
            return URI.create(directTimetableUrl).getRawPath().equals(URI.create(value).getRawPath());
        }

        String entryUrl() {
            if (mobileCasUrl != null) return mobileCasUrl;
            return primaryUrl != null ? primaryUrl : directTimetableUrl;
        }

        boolean isMobileCasEntry(String value) {
            return mobileCasUrl != null && directHost(value) != null
                    && URI.create(mobileCasUrl).getRawPath().equals(URI.create(value).getRawPath());
        }

        boolean isLoginPage(String value) {
            if (isDirectLogin(value) || isMobileCasEntry(value)) return true;
            String host = allowedHost(value);
            String teaching = teachingHttpHost(value);
            if (host == null && teaching == null) return false;
            String path = URI.create(value).getRawPath();
            if (loginHost.equals(host)) return true;
            if (isWebVpn(value)) {
                return path.startsWith("/rump_frontend/login")
                        || path.contains("/authserver/") || path.contains("/auth/oauth/") || path.contains("/auth/cas/");
            }
            return (teaching != null || (host != null && host.equals(allowedHost(teachingPortalUrl))))
                    && (path.startsWith("/auth/oauth/") || path.startsWith("/auth/cas/") || path.startsWith("/authserver/"));
        }

        String allowedHost(String value) {
            if (value == null) return null;
            try {
                URI uri = new URI(value);
                if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getHost() == null) {
                    return null;
                }
                String host = uri.getHost().toLowerCase(Locale.ROOT);
                return host.equals(campusDomain) || host.endsWith("." + campusDomain) || loginHost.equals(host)
                    ? host : null;
            } catch (URISyntaxException invalidUrl) {
                return null;
            }
        }
    }
}
