class DocState {
  final int? id;
  final String status;
  final String? level;
  final String? expiryDate;
  final int? daysLeft;
  final String? note;
  final String? plateNumber;
  final String? vehicleMake;
  final String? vehicleModel;
  final int? vehicleYear;
  final String? vehicleColor;
  final int? vehicleSeats;
  final String? documentNumberMasked;
  final String? pendingStatus;
  final String? pendingNote;

  const DocState({
    required this.id,
    required this.status,
    this.level,
    this.expiryDate,
    this.daysLeft,
    this.note,
    this.plateNumber,
    this.vehicleMake,
    this.vehicleModel,
    this.vehicleYear,
    this.vehicleColor,
    this.vehicleSeats,
    this.documentNumberMasked,
    this.pendingStatus,
    this.pendingNote,
  });

  bool get submitted => status != 'NOT_SUBMITTED';

  factory DocState.fromJson(Map<String, dynamic> j) {
    return DocState(
      id: (j['id'] as num?)?.toInt(),
      status: (j['status'] as String?) ?? 'NOT_SUBMITTED',
      level: j['level'] as String?,
      expiryDate: j['expiryDate'] as String?,
      daysLeft: (j['daysLeft'] as num?)?.toInt(),
      note: j['note'] as String?,
      plateNumber: j['plateNumber'] as String?,
      vehicleMake: j['vehicleMake'] as String?,
      vehicleModel: j['vehicleModel'] as String?,
      vehicleYear: (j['vehicleYear'] as num?)?.toInt(),
      vehicleColor: j['vehicleColor'] as String?,
      vehicleSeats: (j['vehicleSeats'] as num?)?.toInt(),
      documentNumberMasked: j['documentNumberMasked'] as String?,
      pendingStatus: j['pendingStatus'] as String?,
      pendingNote: j['pendingNote'] as String?,
    );
  }
}

class VerificationSummary {
  final DocState vehicle;
  final DocState license;
  final bool canDrive;
  final String? message;

  const VerificationSummary({
    required this.vehicle,
    required this.license,
    required this.canDrive,
    required this.message,
  });

  factory VerificationSummary.fromJson(Map<String, dynamic> j) {
    return VerificationSummary(
      vehicle: DocState.fromJson(j['vehicle'] as Map<String, dynamic>),
      license: DocState.fromJson(j['license'] as Map<String, dynamic>),
      canDrive: j['canDrive'] as bool? ?? false,
      message: j['message'] as String?,
    );
  }

  // days until the nearest expiry among the accepted documents
  int? get soonestExpiryDays {
    final days =
        [vehicle, license]
            .where((d) => d.status == 'APPROVED' && d.daysLeft != null)
            .map((d) => d.daysLeft!)
            .toList()
          ..sort();
    return days.isEmpty ? null : days.first;
  }
}
