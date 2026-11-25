package com.bns.bnsride.controller;

import com.bns.bnsride.dto.ProfileResponse;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.TripRepository;
import com.bns.bnsride.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.bns.bnsride.commute.CommuteRoleSync;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@RestController
public class ProfileController {

    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9]{9,15}$");
    private static final int PHOTO_SIDE = 512;
    private static final long MAX_PIXELS = 40_000_000L;

    private final UserRepository userRepository;
    private final TripRepository tripRepository;
    private final BookingRepository bookingRepository;
    private final PasswordEncoder passwordEncoder;
    private final CommuteRoleSync commuteRoleSync;
    private final Path photoDir;

    public ProfileController(UserRepository userRepository,
                             TripRepository tripRepository,
                             BookingRepository bookingRepository,
                             PasswordEncoder passwordEncoder,
                             CommuteRoleSync commuteRoleSync,
                             @Value("${app.upload-dir:uploads}") String uploadDir) {
        this.userRepository = userRepository;
        this.tripRepository = tripRepository;
        this.bookingRepository = bookingRepository;
        this.passwordEncoder = passwordEncoder;
        this.commuteRoleSync = commuteRoleSync;
        this.photoDir = Paths.get(uploadDir, "profile").toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.photoDir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    private Optional<User> current(Authentication authentication) {
        return userRepository.findByUniversityEmail(authentication.getName());
    }

    private ProfileResponse toResponse(User u) {
        boolean hasPhoto = false;
        long version = 0;
        if (u.getPhotoFile() != null) {
            Path p = photoDir.resolve(u.getPhotoFile());
            if (Files.exists(p)) {
                hasPhoto = true;
                try {
                    version = Files.getLastModifiedTime(p).toMillis();
                } catch (IOException ignored) {
                }
            }
        }

        int count;
        if ("DRIVER".equals(u.getRole())) {
            count = (int) tripRepository.findByDriverIdOrderByDepartureTimeDesc(u.getId())
                    .stream().filter(t -> !"CANCELLED".equals(t.getStatus())).count();
        } else {
            count = (int) bookingRepository.findByPassengerIdOrderByCreatedAtDesc(u.getId())
                    .stream().filter(b -> "CONFIRMED".equals(b.getStatus())).count();
        }

        return new ProfileResponse(
                u.getId(),
                u.getFullName(),
                u.getUniversityEmail(),
                u.getPhone(),
                u.getGender(),
                u.getRole(),
                u.getUniversity() == null ? null : u.getUniversity().getName(),
                u.isVerified(),
                hasPhoto,
                version,
                u.getCreatedAt() == null ? null : u.getCreatedAt().toLocalDate().toString(),
                count,
                u.averageRating(),
                u.getRatingCount()
        );
    }

    @GetMapping("/api/profile")
    public ResponseEntity<?> get(Authentication authentication) {
        Optional<User> found = current(authentication);
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        return ResponseEntity.ok(toResponse(found.get()));
    }

    @PostMapping("/api/profile")
    public ResponseEntity<?> update(@RequestBody Map<String, String> body,
                                    Authentication authentication) {
        Optional<User> found = current(authentication);
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User user = found.get();

        String name = body.get("fullName") == null ? "" : body.get("fullName").trim();
        if (name.length() < 2 || name.length() > 60) {
            return error(HttpStatus.BAD_REQUEST, "Name must be between 2 and 60 characters");
        }

        String phone = body.get("phone") == null
                ? "" : body.get("phone").replaceAll("[\\s-]", "");
        if (!phone.isEmpty() && !PHONE.matcher(phone).matches()) {
            return error(HttpStatus.BAD_REQUEST, "Enter a valid phone number");
        }

        user.setFullName(name);
        user.setPhone(phone.isEmpty() ? null : phone);
        userRepository.save(user);

        return ResponseEntity.ok(toResponse(user));
    }

    @PostMapping("/api/profile/password")
    public ResponseEntity<?> changePassword(@RequestBody Map<String, String> body,
                                            Authentication authentication) {
        Optional<User> found = current(authentication);
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User user = found.get();

        String oldPass = body.get("currentPassword");
        String newPass = body.get("newPassword");

        if (oldPass == null || !passwordEncoder.matches(oldPass, user.getPassword())) {
            return error(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        if (newPass == null || newPass.length() < 6) {
            return error(HttpStatus.BAD_REQUEST, "New password must be at least 6 characters");
        }
        if (newPass.equals(oldPass)) {
            return error(HttpStatus.BAD_REQUEST, "New password must be different");
        }

        user.setPassword(passwordEncoder.encode(newPass));
        userRepository.save(user);

                return ResponseEntity.ok(Map.of("message", "Password changed"));
    }

    private static final java.util.Set<String> LIVE = java.util.Set.of("OPEN", "FULL", "IN_PROGRESS");

    @PostMapping("/api/profile/role")
    public ResponseEntity<?> changeRole(@RequestBody Map<String, String> body,
                                        Authentication authentication) {
        Optional<User> found = current(authentication);
        if (found.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        User user = found.get();

        String role = body.get("role") == null ? "" : body.get("role").trim().toUpperCase();
        if (!role.equals("DRIVER") && !role.equals("PASSENGER"))
            return error(HttpStatus.BAD_REQUEST, "Role must be DRIVER or PASSENGER");
        if ("ADMIN".equals(user.getRole()))
            return error(HttpStatus.FORBIDDEN, "Admin accounts cannot change role");
        if (role.equals(user.getRole())) return ResponseEntity.ok(toResponse(user));

        if (role.equals("PASSENGER")) {
            boolean liveTrips = tripRepository.findByDriverIdOrderByDepartureTimeDesc(user.getId())
                    .stream().anyMatch(t -> LIVE.contains(t.getStatus()));
            if (liveTrips) return error(HttpStatus.CONFLICT,
                    "Cancel or finish your upcoming trips before switching to passenger");
        } else {
            boolean liveBookings = bookingRepository.findByPassengerIdOrderByCreatedAtDesc(user.getId())
                    .stream().anyMatch(b -> ("PENDING".equals(b.getStatus()) || "CONFIRMED".equals(b.getStatus()))
                            && LIVE.contains(b.getTrip().getStatus()));
            if (liveBookings) return error(HttpStatus.CONFLICT,
                    "Cancel or finish your current bookings before switching to driver");
        }

        user.setRole(role);
        userRepository.save(user);
        commuteRoleSync.onRoleChanged(user, role);
        return ResponseEntity.ok(toResponse(user));
    }

    
    @PostMapping("/api/profile/photo")
    public ResponseEntity<?> uploadPhoto(@RequestParam("file") MultipartFile file,
                                         Authentication authentication) {
        Optional<User> found = current(authentication);
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User user = found.get();

        if (file.isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "No file received");
        }

        BufferedImage img;
        try (InputStream in = file.getInputStream()) {
            img = ImageIO.read(in);
        } catch (IOException e) {
            return error(HttpStatus.BAD_REQUEST, "Could not read the image");
        }
        if (img == null) {
            return error(HttpStatus.BAD_REQUEST, "The file is not a valid image");
        }
        if ((long) img.getWidth() * img.getHeight() > MAX_PIXELS) {
            return error(HttpStatus.BAD_REQUEST, "The image is too large");
        }

        int side = Math.min(img.getWidth(), img.getHeight());
        BufferedImage square = img.getSubimage(
                (img.getWidth() - side) / 2, (img.getHeight() - side) / 2, side, side);
        int out = Math.min(side, PHOTO_SIDE);

        BufferedImage rgb = new BufferedImage(out, out, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, out, out);
        g.drawImage(square, 0, 0, out, out, null);
        g.dispose();

        String fileName = user.getId() + ".jpg";
        try {
            ImageIO.write(rgb, "jpg", photoDir.resolve(fileName).toFile());
        } catch (IOException e) {
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "Could not save the photo");
        }

        user.setPhotoFile(fileName);
        userRepository.save(user);

        return ResponseEntity.ok(toResponse(user));
    }

    @PostMapping("/api/profile/photo/delete")
    public ResponseEntity<?> deletePhoto(Authentication authentication) {
        Optional<User> found = current(authentication);
        if (found.isEmpty()) {
            return error(HttpStatus.UNAUTHORIZED, "User not found");
        }
        User user = found.get();

        if (user.getPhotoFile() != null) {
            try {
                Files.deleteIfExists(photoDir.resolve(user.getPhotoFile()));
            } catch (IOException ignored) {
            }
            user.setPhotoFile(null);
            userRepository.save(user);
        }

        return ResponseEntity.ok(toResponse(user));
    }

    @GetMapping("/api/users/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable Long id) {
        Optional<User> found = userRepository.findById(id);
        if (found.isEmpty() || found.get().getPhotoFile() == null) {
            return ResponseEntity.notFound().build();
        }
        Path p = photoDir.resolve(found.get().getPhotoFile());
        if (!Files.exists(p)) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
                    .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                    .body(Files.readAllBytes(p));
        } catch (IOException e) {
            return ResponseEntity.internalServerError().build();
        }
    }
}