class Profile {
  final int id;
  final String fullName;
  final String universityEmail;
  final String? phone;
  final String gender;
  final String role;
  final String? universityName;
  final bool verified;
  final bool hasPhoto;
  final int photoVersion;
  final String? memberSince;
  final int count;
  final double? ratingAverage;
  final int ratingCount;

  const Profile({
    required this.id,
    required this.fullName,
    required this.universityEmail,
    required this.phone,
    required this.gender,
    required this.role,
    required this.universityName,
    required this.verified,
    required this.hasPhoto,
    required this.photoVersion,
    required this.memberSince,
    required this.count,
    this.ratingAverage,
    this.ratingCount = 0,
  });

  factory Profile.fromJson(Map<String, dynamic> j) {
    return Profile(
      id: (j['id'] as num).toInt(),
      fullName: j['fullName'] as String,
      universityEmail: j['universityEmail'] as String,
      phone: j['phone'] as String?,
      gender: (j['gender'] as String?) ?? '',
      role: j['role'] as String,
      universityName: j['universityName'] as String?,
      verified: j['verified'] as bool? ?? false,
      hasPhoto: j['hasPhoto'] as bool? ?? false,
      photoVersion: (j['photoVersion'] as num?)?.toInt() ?? 0,
      memberSince: j['memberSince'] as String?,
      count: (j['count'] as num?)?.toInt() ?? 0,
      ratingAverage: (j['ratingAverage'] as num?)?.toDouble(),
      ratingCount: (j['ratingCount'] as num?)?.toInt() ?? 0,
    );
  }
}
