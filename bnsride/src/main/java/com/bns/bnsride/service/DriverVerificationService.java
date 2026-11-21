package com.bns.bnsride.service;

import com.bns.bnsride.model.DriverDocument;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.DriverDocumentRepository;
import com.bns.bnsride.repository.TripRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

@Service
public class DriverVerificationService {

    public static final String VEHICLE = "VEHICLE_LICENSE";
    public static final String DRIVING = "DRIVING_LICENSE";

    private static final int CHALLENGE_SECONDS = 600;
    private static final int MAX_SUBMISSIONS_PER_DAY = 5;
    private static final int MAX_ANALYSIS_FAILURES = 3;
    private static final int REVIEW_THRESHOLD = 40;
    private static final int NEAR_DUPLICATE_BITS = 2;
    private static final int[] WARN_DAYS = {1, 3, 7, 14, 30};
    private static final List<String> ACTIVE = List.of("APPROVED", "NEEDS_REVIEW");
    private static final Pattern PLATE = Pattern.compile("^[A-Z0-9]{3,10}$");
    private static final Pattern LICENSE_NO = Pattern.compile("^[A-Z0-9]{4,20}$");
    private static final Pattern NAME_PART = Pattern.compile("^[A-Za-z][A-Za-z '\\-]{1,39}$");

    public static class RateLimited extends RuntimeException {
        public RateLimited(String message) {
            super(message);
        }
    }

    public record Challenge(String token, int expiresInSeconds) {
    }

    public record GateResult(boolean ok, String code, String message) {
        static GateResult allowed() {
            return new GateResult(true, null, null);
        }

        static GateResult denied(String code, String message) {
            return new GateResult(false, code, message);
        }
    }

    public record DocState(Long id, String status, String level, String expiryDate, Integer daysLeft,
                           String note, String plateNumber, String vehicleMake, String vehicleModel,
                           Integer vehicleYear, String vehicleColor, Integer vehicleSeats,
                           String documentNumberMasked, String submittedAt,
                           String pendingStatus, String pendingNote) {
    }

    public record Summary(DocState vehicle, DocState license, boolean canDrive, String message) {
    }

    private record ChallengeData(Long userId, String type, Instant expires) {
    }

    private final DriverDocumentRepository documents;
    private final DocumentImageService images;
    private final DocumentAnalyzerClient analyzer;
    private final VehicleRegistryClient registry;
    private final NotificationService notifications;
    private final TripRepository trips;
    private final TripCancellationService cancellation;
    private final boolean required;
    private final boolean autoApprove;
    private final boolean analyzerRequired;
    private final boolean firstAlwaysReview;

    private final SecureRandom random = new SecureRandom();
    private final Map<String, ChallengeData> challenges = new ConcurrentHashMap<>();
    // failed photo checks per driver and document type, kept for 24 hours
    private final Map<String, List<Instant>> analysisFailures = new ConcurrentHashMap<>();

    public DriverVerificationService(DriverDocumentRepository documents,
                                     DocumentImageService images,
                                     DocumentAnalyzerClient analyzer,
                                     VehicleRegistryClient registry,
                                     NotificationService notifications,
                                     TripRepository trips,
                                     TripCancellationService cancellation,
                                     @Value("${app.verification.required:true}") boolean required,
                                     @Value("${app.verification.auto-approve-basic:true}") boolean autoApprove,
                                     @Value("${app.verification.analyzer-required:false}") boolean analyzerRequired,
                                     @Value("${app.verification.first-always-review:true}") boolean firstAlwaysReview) {
        this.documents = documents;
        this.images = images;
        this.analyzer = analyzer;
        this.registry = registry;
        this.notifications = notifications;
        this.trips = trips;
        this.cancellation = cancellation;
        this.required = required;
        this.autoApprove = autoApprove;
        this.analyzerRequired = analyzerRequired;
        this.firstAlwaysReview = firstAlwaysReview;
    }

    // ---------------- live capture session ----------------

    public Challenge issueChallenge(User user, String rawType) {
        String type = normalizeType(rawType);
        Instant now = Instant.now();
        challenges.entrySet().removeIf(e -> e.getValue().expires().isBefore(now));

        byte[] raw = new byte[24];
        random.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        challenges.put(token, new ChallengeData(user.getId(), type, now.plusSeconds(CHALLENGE_SECONDS)));
        return new Challenge(token, CHALLENGE_SECONDS);
    }

    private void requireChallenge(String token, Long userId, String type) {
        ChallengeData c = token == null ? null : challenges.get(token);
        if (c == null || c.expires().isBefore(Instant.now())
                || !c.userId().equals(userId) || !c.type().equals(type)) {
            throw new IllegalArgumentException(
                    "The camera session expired. Open the camera again and retake the photo");
        }
    }

    // ---------------- submitting a document ----------------

    @Transactional
    public void submit(User user, String rawType, String token, MultipartFile file, Map<String, String> f) {
        String type = normalizeType(rawType);
        requireChallenge(token, user.getId(), type);

        long recent = documents.countByUserIdAndTypeAndCreatedAtAfter(
                user.getId(), type, LocalDateTime.now().minusDays(1));
        if (recent >= MAX_SUBMISSIONS_PER_DAY) {
            throw new RateLimited("Too many uploads today. Try again tomorrow");
        }

        DriverDocument doc = new DriverDocument();
        doc.setUser(user);
        doc.setType(type);
        doc.setExpiryDate(parseExpiry(f.get("expiryDate")));

        List<String> flags = new ArrayList<>();
        int score = 0;
        String claimed;
        String familyName = "";
        String givenName = "";

        if (DRIVING.equals(type)) {
            String number = clean(f.get("documentNumber"));
            if (!LICENSE_NO.matcher(number).matches()) {
                throw new IllegalArgumentException(
                        "Enter the license number exactly as printed on the license");
            }
            if (documents.existsByTypeAndDocumentNumberAndUserIdNotAndStatusIn(
                    type, number, user.getId(), ACTIVE)) {
                throw new IllegalArgumentException(
                        "This license number is already registered to another account");
            }
            doc.setDocumentNumber(number);
            claimed = number;
            // field 1 and field 2 of the license, as printed in English
            familyName = englishName(f.get("familyName"), "family name", 1);
            givenName = englishName(f.get("givenName"), "given name", 2);
            doc.setLicenseFamilyName(familyName);
            doc.setLicenseGivenName(givenName);
        } else {
            String plate = clean(f.get("plateNumber"));
            if (!PLATE.matcher(plate).matches()) {
                throw new IllegalArgumentException(
                        "Enter the plate number exactly as printed on the vehicle license");
            }
            doc.setPlateNumber(plate);
            doc.setVehicleMake(text(f.get("vehicleMake"), "Vehicle make", 2, 40));
            doc.setVehicleModel(text(f.get("vehicleModel"), "Vehicle model", 1, 40));
            String color = f.get("vehicleColor");
            doc.setVehicleColor(color == null || color.isBlank() ? null : text(color, "Color", 2, 30));
            doc.setVehicleYear(intIn(f.get("vehicleYear"), "Vehicle year", 1980, LocalDate.now().getYear() + 1));
            doc.setVehicleSeats(intIn(f.get("vehicleSeats"), "Number of seats", 2, 9));

            // two siblings can legitimately share a car, so this goes to review instead of being refused
            if (documents.existsByTypeAndPlateNumberAndUserIdNotAndStatusIn(
                    type, plate, user.getId(), ACTIVE)) {
                flags.add("PLATE_SHARED_WITH_OTHER_ACCOUNT");
                score += 50;
            }
            claimed = plate;
        }

        DocumentImageService.Stored img = images.store(user.getId(), file);
        try {
            if (documents.existsByImageSha256AndUserIdNot(img.sha256(), user.getId())
                    || nearDuplicate(img.dhash(), user.getId())) {
                throw new IllegalArgumentException(
                        "This photo was already submitted by another account. Take a new photo of your own document");
            }

            String level = "BASIC";

            // read the photo and check that what was typed is really on the document
            if (analyzer.enabled()) {
                DocumentAnalyzerClient.Result a = analyzer.analyze(
                        images.read(img.fileName()), type, doc.getExpiryDate(), claimed, user.getFullName(),
                        familyName, givenName);

                if (!a.available()) {
                    if (analyzerRequired) {
                        throw new IllegalArgumentException(
                                "The verification service is busy. Try again in a few minutes");
                    }
                    flags.add("ANALYZER_UNAVAILABLE");
                } else {
                    // a photo that does not look like the real card is always sent back, it never reaches the admin
                    if (DRIVING.equals(type) && "FAIL".equals(a.structure())) {
                        int tries = registerFailure(user.getId(), type);
                        throw new IllegalArgumentException(tries >= MAX_ANALYSIS_FAILURES
                                ? "We could not accept this photo as a Palestinian driving license. Use the real card, flat and in good light. If it is real and keeps failing, contact BNS Ride support"
                                : "This does not look like a Palestinian driving license. Lay the card flat in good light, with all four corners visible, and retake the photo");
                    }
                    boolean expiryOk = "EXACT".equals(a.expiry());
                    boolean numberOk = "EXACT".equals(a.number());
                    boolean namesOk = !DRIVING.equals(type)
                            || (!"NONE".equals(a.family()) && !"NONE".equals(a.given()));

                    if (!expiryOk || !numberOk || !namesOk) {
                        // the first attempts are sent back for a retake; after that a person looks at it
                        if (registerFailure(user.getId(), type) < MAX_ANALYSIS_FAILURES) {
                            throw new IllegalArgumentException(mismatchMessage(type, expiryOk, numberOk, namesOk));
                        }
                        flags.add("PHOTO_DOES_NOT_MATCH_DATA");
                        score += 60;
                    } else {
                        analysisFailures.remove(user.getId() + ":" + type);
                    }

                    if (!a.typeEvidence()) {
                        flags.add(DRIVING.equals(type) ? "NOT_A_DRIVING_LICENSE" : "NO_VEHICLE_ID_FOUND");
                        score += DRIVING.equals(type) ? 60 : 30;
                    }

                    boolean nameOk = true;
                    if (a.nameChecked()) {
                        if (a.nameMatched() == 0) {
                            flags.add("NAME_MISMATCH");
                            score += 60;
                            nameOk = false;
                        } else if (a.nameMatched() < a.nameTotal()) {
                            flags.add("NAME_PARTIAL_MATCH");
                            score += 20;
                            nameOk = false;
                        }
                    }

                    if (DRIVING.equals(type)) {
                        // the names printed on the card must belong to this account (spelling may differ:
                        // Rouzan / Razan / رزان), and field 1 must be the one printed above field 2
                        if ("NONE".equals(a.bind())) {
                            flags.add("CARD_NAME_NOT_ACCOUNT_NAME");
                            score += 60;
                            nameOk = false;
                        } else if (!"GOOD".equals(a.bind())) {
                            flags.add("ACCOUNT_NAME_UNCLEAR");
                            score += 40;
                            nameOk = false;
                        }
                        if ("BAD".equals(a.order())) {
                            flags.add("NAME_ORDER_SWAPPED");
                            score += 30;
                            nameOk = false;
                        }
                        if ("WEAK".equals(a.structure())) {
                            flags.add("LAYOUT_NOT_RECOGNISED");
                            score += 40;
                        }
                    }
                    if ("NEAR".equals(a.number())) {
                        flags.add("NUMBER_NEAR_MATCH");
                        score += 40;
                    }

                    // VERIFIED = everything typed was found in the photo and nothing looked wrong.
                    // A driving license also needs the name to have been compared.
                    boolean nameCompared = !DRIVING.equals(type) || a.nameChecked();
                    if (flags.isEmpty() && expiryOk && "EXACT".equals(a.number())
                            && a.typeEvidence() && nameOk && nameCompared) {
                        level = "VERIFIED";
                    }
                }
            }

            if (VEHICLE.equals(type)) {
                score += registryCheck(doc, claimed, flags);
                if (!flags.isEmpty()) {
                    level = "BASIC";
                }
            }

            doc.setImageFile(img.fileName());
            doc.setImageSha256(img.sha256());
            doc.setImageDhash(img.dhash());
            doc.setRiskScore(score);
            String joined = String.join(",", flags);
            doc.setRiskFlags(flags.isEmpty() ? null : joined.substring(0, Math.min(joined.length(), 400)));

            // Automatic approval only when every check was clean (VERIFIED) AND this is a renewal of a
            // document an admin already approved. The first document of each kind is always seen by a person.
            boolean trusted = !firstAlwaysReview || isRenewal(user, type, claimed);
            boolean review = !autoApprove || score >= REVIEW_THRESHOLD || !trusted || !"VERIFIED".equals(level);
            doc.setStatus(review ? "NEEDS_REVIEW" : "APPROVED");
            doc.setLevel(review ? null : level);
            documents.save(doc);

            if (!review) {
                supersedeOthers(user.getId(), type, doc.getId());
            }
            challenges.remove(token);

            if (review) {
                // a document that is still valid stays valid while the new one is checked
                DriverDocument current = null;
                for (DriverDocument x : documents.findByUserIdAndTypeOrderByIdDesc(user.getId(), type)) {
                    if (!x.getId().equals(doc.getId()) && "APPROVED".equals(x.getStatus())) {
                        current = x;
                        break;
                    }
                }
                String text = current != null
                        ? "We are checking your new " + label(type).toLowerCase(Locale.ROOT)
                          + ". Your current one stays valid until " + current.getExpiryDate()
                          + ". You will be notified as soon as it is done"
                        : "We are checking your " + label(type).toLowerCase(Locale.ROOT)
                          + ". You will be notified as soon as it is done";
                notifications.send(user, "DOCUMENT_REVIEW", label(type) + " under review", text, null);
            } else {
                notifications.send(user, "DOCUMENT_APPROVED", label(type) + " accepted",
                        "Your " + label(type).toLowerCase(Locale.ROOT) + " is on file until "
                                + doc.getExpiryDate(), null);
            }
        } catch (RuntimeException e) {
            images.delete(img.fileName());
            throw e;
        }
    }

    private int registerFailure(Long userId, String type) {
        String key = userId + ":" + type;
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(86_400);
        List<Instant> list = analysisFailures.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
        list.removeIf(t -> t.isBefore(cutoff));
        list.add(now);
        return list.size();
    }

    private static String mismatchMessage(String type, boolean expiryOk, boolean numberOk, boolean namesOk) {
        String what = DRIVING.equals(type) ? "license number" : "plate number";
        List<String> problems = new ArrayList<>();
        if (!expiryOk) problems.add("the expiry date");
        if (!numberOk) problems.add("the " + what);
        if (!namesOk) problems.add("the name");
        return "We could not find " + String.join(" and ", problems) + " you entered in the photo. "
                + "Check what you typed, then retake the photo flat and in good light";
    }

    // a plate that exists in the Israeli registry must match what the driver typed; not found says nothing
    private int registryCheck(DriverDocument doc, String plate, List<String> flags) {
        Optional<VehicleRegistryClient.Info> info = registry.lookup(plate);
        if (info.isEmpty()) return 0;
        int add = 0;
        Integer year = info.get().year();
        if (year != null && doc.getVehicleYear() != null && !year.equals(doc.getVehicleYear())) {
            flags.add("REGISTRY_YEAR_DIFFERS");
            add += 30;
        }
        LocalDate until = info.get().validUntil();
        if (until != null && !until.equals(doc.getExpiryDate())) {
            flags.add("REGISTRY_EXPIRY_DIFFERS");
            add += 20;
        }
        return add;
    }

    // same license number / plate as a document an admin approved before (and not withdrawn since)
    private boolean isRenewal(User user, String type, String number) {
        for (DriverDocument d : documents.findByUserIdAndTypeOrderByIdDesc(user.getId(), type)) {
            boolean sameItem = DRIVING.equals(type)
                    ? Objects.equals(d.getDocumentNumber(), number)
                    : Objects.equals(d.getPlateNumber(), number);
            if (sameItem && "REVIEWED".equals(d.getLevel()) && d.getDecidedBy() != null
                    && List.of("APPROVED", "EXPIRED", "SUPERSEDED").contains(d.getStatus())) {
                return true;
            }
        }
        return false;
    }

    private static String englishName(String raw, String what, int field) {
        String s = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (!NAME_PART.matcher(s).matches()) {
            throw new IllegalArgumentException("Enter the " + what
                    + " exactly as printed in English on the license (field " + field + ")");
        }
        return s.toUpperCase(Locale.ROOT);
    }

    private boolean nearDuplicate(long hash, Long userId) {
        for (DriverDocument d : documents.findByImageDhashIsNotNullAndUserIdNot(userId)) {
            if (Long.bitCount(hash ^ d.getImageDhash()) <= NEAR_DUPLICATE_BITS) {
                return true;
            }
        }
        return false;
    }

    private void supersedeOthers(Long userId, String type, Long keepId) {
        for (DriverDocument d : documents.findByUserIdAndTypeOrderByIdDesc(userId, type)) {
            if (!d.getId().equals(keepId) && ACTIVE.contains(d.getStatus())) {
                d.setStatus("SUPERSEDED");
                documents.save(d);
            }
        }
    }

    // ---------------- what the app shows ----------------

    public Summary summary(User user) {
        List<DriverDocument> vehicle = documents.findByUserIdAndTypeOrderByIdDesc(user.getId(), VEHICLE);
        List<DriverDocument> license = documents.findByUserIdAndTypeOrderByIdDesc(user.getId(), DRIVING);
        GateResult gate = checkCanDrive(user, LocalDateTime.now(), null);
        return new Summary(state(vehicle), state(license), gate.ok(), gate.message());
    }

    // the approved document if there is one, otherwise the newest one that is not superseded
    private static DriverDocument effective(List<DriverDocument> list) {
        for (DriverDocument d : list) {
            if ("APPROVED".equals(d.getStatus())) return d;
        }
        for (DriverDocument d : list) {
            if (!"SUPERSEDED".equals(d.getStatus())) return d;
        }
        return null;
    }

    private DocState state(List<DriverDocument> list) {
        DriverDocument d = effective(list);
        if (d == null) {
            return new DocState(null, "NOT_SUBMITTED", null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null);
        }

        int left = (int) ChronoUnit.DAYS.between(LocalDate.now(), d.getExpiryDate());
        String status = "APPROVED".equals(d.getStatus()) && left < 0 ? "EXPIRED" : d.getStatus();

        DriverDocument newest = list.get(0);
        String pendingStatus = null;
        String pendingNote = null;
        if (!newest.getId().equals(d.getId())
                && ("NEEDS_REVIEW".equals(newest.getStatus()) || "REJECTED".equals(newest.getStatus()))) {
            pendingStatus = newest.getStatus();
            pendingNote = newest.getDecisionNote();
        }

        String number = d.getDocumentNumber();
        String masked = number == null ? null
                : "***" + number.substring(Math.max(0, number.length() - 3));

        return new DocState(d.getId(), status, d.getLevel(), d.getExpiryDate().toString(), left,
                d.getDecisionNote(), d.getPlateNumber(), d.getVehicleMake(), d.getVehicleModel(),
                d.getVehicleYear(), d.getVehicleColor(), d.getVehicleSeats(), masked,
                d.getCreatedAt().toString(), pendingStatus, pendingNote);
    }

    // ---------------- the gate in front of creating a trip ----------------

    public GateResult checkCanDrive(User driver, LocalDateTime departure, Integer seats) {
        if (!required) return GateResult.allowed();

        LocalDate day = departure.toLocalDate();
        GateResult r = checkDoc(driver, DRIVING, day);
        if (!r.ok()) return r;
        r = checkDoc(driver, VEHICLE, day);
        if (!r.ok()) return r;

        DriverDocument vehicle = effective(documents.findByUserIdAndTypeOrderByIdDesc(driver.getId(), VEHICLE));
        if (seats != null && vehicle != null && vehicle.getVehicleSeats() != null
                && seats > vehicle.getVehicleSeats() - 1) {
            int max = vehicle.getVehicleSeats() - 1;
            return GateResult.denied("TOO_MANY_SEATS",
                    "Your vehicle has " + vehicle.getVehicleSeats()
                            + " seats including yours, so you can offer at most " + max);
        }
        return GateResult.allowed();
    }

    private GateResult checkDoc(User user, String type, LocalDate day) {
        String label = label(type).toLowerCase(Locale.ROOT);
        DriverDocument d = effective(documents.findByUserIdAndTypeOrderByIdDesc(user.getId(), type));
        if (d == null) {
            return GateResult.denied("DOCUMENT_REQUIRED", "Upload your " + label + " to offer trips");
        }
        return switch (d.getStatus()) {
            case "NEEDS_REVIEW" -> GateResult.denied("DOCUMENT_PENDING",
                    "Your " + label + " is being reviewed");
            case "REJECTED" -> GateResult.denied("DOCUMENT_REJECTED",
                    "Your " + label + " was rejected. Upload a new photo");
            case "EXPIRED" -> GateResult.denied("DOCUMENT_EXPIRED",
                    "Your " + label + " has expired. Upload the renewed one");
            case "APPROVED" -> {
                if (d.getExpiryDate().isBefore(LocalDate.now())) {
                    yield GateResult.denied("DOCUMENT_EXPIRED",
                            "Your " + label + " has expired. Upload the renewed one");
                }
                if (d.getExpiryDate().isBefore(day)) {
                    yield GateResult.denied("DOCUMENT_EXPIRES_BEFORE_TRIP",
                            "Your " + label + " expires on " + d.getExpiryDate()
                                    + ", before this trip. Upload the renewed one first");
                }
                yield GateResult.allowed();
            }
            default -> GateResult.denied("DOCUMENT_REQUIRED", "Upload your " + label + " to offer trips");
        };
    }

    // ---------------- admin decisions (only for flagged documents) ----------------

    @Transactional
    public void approve(DriverDocument d, User admin, String note) {
        if (!"NEEDS_REVIEW".equals(d.getStatus())) {
            throw new IllegalArgumentException("Only documents waiting for review can be approved");
        }
        if (d.getExpiryDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("This document has already expired");
        }
        d.setStatus("APPROVED");
        d.setLevel("REVIEWED");
        d.setDecidedBy(admin);
        d.setDecidedAt(LocalDateTime.now());
        d.setDecisionNote(clip(note));
        documents.save(d);
        supersedeOthers(d.getUser().getId(), d.getType(), d.getId());

        notifications.send(d.getUser(), "DOCUMENT_APPROVED", label(d.getType()) + " accepted",
                "Your " + label(d.getType()).toLowerCase(Locale.ROOT) + " was reviewed and accepted", null);
    }

    @Transactional
    public void reject(DriverDocument d, User admin, String reason) {
        if (!ACTIVE.contains(d.getStatus())) {
            throw new IllegalArgumentException("This document cannot be rejected");
        }
        boolean wasApproved = "APPROVED".equals(d.getStatus());

        d.setStatus("REJECTED");
        d.setDecidedBy(admin);
        d.setDecidedAt(LocalDateTime.now());
        d.setDecisionNote(clip(reason));
        documents.save(d);

        notifications.send(d.getUser(), "DOCUMENT_REJECTED", label(d.getType()) + " rejected",
                "Your " + label(d.getType()).toLowerCase(Locale.ROOT) + " was rejected: " + clip(reason)
                        + ". Upload a new photo", null);

        if (wasApproved) {
            enforceAccess(d.getUser(), "The driver's " + label(d.getType()).toLowerCase(Locale.ROOT)
                    + " was withdrawn.");
        }
    }

    // ---------------- expiry: warnings and automatic suspension ----------------

    @Transactional
    public void housekeeping() {
        LocalDate today = LocalDate.now();

        for (DriverDocument d : documents.findByStatusAndExpiryDateBefore("APPROVED", today)) {
            d.setStatus("EXPIRED");
            documents.save(d);

            String label = label(d.getType());
            notifications.send(d.getUser(), "DOCUMENT_EXPIRED", label + " expired",
                    "Your " + label.toLowerCase(Locale.ROOT) + " expired on " + d.getExpiryDate()
                            + ". You cannot offer trips until you upload the renewed one", null);
            enforceAccess(d.getUser(), "The driver's " + label.toLowerCase(Locale.ROOT) + " expired.");
        }

        for (DriverDocument d : documents.findByStatusAndExpiryDateBetween(
                "APPROVED", today, today.plusDays(30))) {
            int left = (int) ChronoUnit.DAYS.between(today, d.getExpiryDate());
            int bracket = bracket(left);
            if (d.getLastWarnedDays() == null || bracket < d.getLastWarnedDays()) {
                d.setLastWarnedDays(bracket);
                documents.save(d);

                String when = left == 0 ? "today" : "in " + left + (left == 1 ? " day" : " days");
                notifications.send(d.getUser(), "DOCUMENT_EXPIRING",
                        label(d.getType()) + " expires soon",
                        "Your " + label(d.getType()).toLowerCase(Locale.ROOT) + " expires " + when
                                + ". Upload the renewed one to keep offering trips", null);
            }
        }
    }

    private static int bracket(int daysLeft) {
        for (int w : WARN_DAYS) {
            if (daysLeft <= w) return w;
        }
        return WARN_DAYS[WARN_DAYS.length - 1];
    }

    // only driver privileges stop: upcoming trips are cancelled, a trip in progress is left alone
    private void enforceAccess(User driver, String message) {
        if (checkCanDrive(driver, LocalDateTime.now(), null).ok()) return;

        LocalDateTime now = LocalDateTime.now();
        for (Trip t : trips.findByDriverIdOrderByDepartureTimeDesc(driver.getId())) {
            boolean notStarted = "OPEN".equals(t.getStatus()) || "FULL".equals(t.getStatus());
            if (notStarted && t.getDepartureTime().isAfter(now)) {
                cancellation.cancel(t, message);
            }
        }
    }

    // ---------------- small helpers ----------------

    private static String normalizeType(String raw) {
        String t = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!VEHICLE.equals(t) && !DRIVING.equals(t)) {
            throw new IllegalArgumentException("Unknown document type");
        }
        return t;
    }

    public static String label(String type) {
        return VEHICLE.equals(type) ? "Vehicle license" : "Driving license";
    }

    // digits of any script (including Arabic-Indic) become 0-9, spaces and dashes are dropped
    private static String clean(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (char c : raw.toCharArray()) {
            if (Character.isDigit(c)) {
                sb.append(Character.digit(c, 10));
            } else if (!Character.isWhitespace(c) && c != '-') {
                sb.append(Character.toUpperCase(c));
            }
        }
        return sb.toString();
    }

    private static String text(String raw, String field, int min, int max) {
        String v = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (v.length() < min || v.length() > max) {
            throw new IllegalArgumentException(
                    field + " must be between " + min + " and " + max + " characters");
        }
        return v;
    }

    private static int intIn(String raw, String field, int min, int max) {
        try {
            int v = Integer.parseInt(clean(raw));
            if (v < min || v > max) throw new NumberFormatException();
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " must be a number between " + min + " and " + max);
        }
    }

    private static LocalDate parseExpiry(String raw) {
        LocalDate d;
        try {
            d = LocalDate.parse(raw == null ? "" : raw.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Enter the expiry date as printed on the document");
        }
        LocalDate today = LocalDate.now();
        if (d.isBefore(today)) {
            throw new IllegalArgumentException("This document has expired. Upload a valid one");
        }
        if (d.isAfter(today.plusYears(15))) {
            throw new IllegalArgumentException("The expiry date looks wrong. Check it and try again");
        }
        return d;
    }

    private static String clip(String s) {
        if (s == null) return null;
        String v = s.trim();
        return v.length() > 300 ? v.substring(0, 300) : v;
    }
}