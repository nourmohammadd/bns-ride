class University {
  final int id;
  final String name;
  final String city;
  final List<String> emailDomains;
  // campus location for Google Maps (added, null when not set)
  final double? latitude;
  final double? longitude;

  const University({
    required this.id,
    required this.name,
    required this.city,
    this.emailDomains = const [],
    this.latitude,
    this.longitude,
  });

  bool get hasLocation => latitude != null && longitude != null;

  factory University.fromJson(Map<String, dynamic> j) {
    return University(
      id: (j['id'] as num).toInt(),
      name: j['name'] as String,
      city: j['city'] as String,
      emailDomains: ((j['emailDomains'] as List?) ?? const [])
          .map((e) => e.toString())
          .toList(),
      latitude: (j['latitude'] as num?)?.toDouble(),
      longitude: (j['longitude'] as num?)?.toDouble(),
    );
  }
}
