class AppNotification {
  final int id;
  final String type;
  final String title;
  final String body;
  final int? tripId;
  final bool read;
  final DateTime createdAt;

  const AppNotification({
    required this.id,
    required this.type,
    required this.title,
    required this.body,
    required this.tripId,
    required this.read,
    required this.createdAt,
  });

  AppNotification asRead() => AppNotification(
    id: id,
    type: type,
    title: title,
    body: body,
    tripId: tripId,
    read: true,
    createdAt: createdAt,
  );

  factory AppNotification.fromJson(Map<String, dynamic> j) {
    return AppNotification(
      id: (j['id'] as num).toInt(),
      type: j['type'] as String,
      title: j['title'] as String,
      body: j['body'] as String,
      tripId: (j['tripId'] as num?)?.toInt(),
      read: j['read'] as bool? ?? false,
      createdAt: DateTime.parse(j['createdAt'] as String),
    );
  }
}
