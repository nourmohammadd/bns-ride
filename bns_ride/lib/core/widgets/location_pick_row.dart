import 'package:flutter/material.dart';
import '../theme/app_colors.dart';
import '../theme/app_text.dart';

/// A field-style row for a map location: tap to choose on the map, optional "use my location"
/// and clear buttons (added for Google Maps).
class LocationPickRow extends StatelessWidget {
  final String label;
  final String? value;
  final String placeholder;
  final VoidCallback onPick;
  final VoidCallback? onUseMyLocation;
  final VoidCallback? onClear;
  final bool busy;

  const LocationPickRow({
    super.key,
    required this.label,
    required this.value,
    required this.onPick,
    this.placeholder = 'Tap to choose on the map',
    this.onUseMyLocation,
    this.onClear,
    this.busy = false,
  });

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label.toUpperCase(), style: AppText.fieldLabel),
        const SizedBox(height: 8),
        Material(
          color: AppColors.field,
          borderRadius: BorderRadius.circular(12),
          child: InkWell(
            onTap: busy ? null : onPick,
            borderRadius: BorderRadius.circular(12),
            child: ConstrainedBox(
              constraints: const BoxConstraints(minHeight: 52),
              child: Padding(
                padding: const EdgeInsets.only(left: 14, right: 4),
                child: Row(
                  children: [
                    Icon(
                      value == null ? Icons.add_location_alt_outlined : Icons.place_rounded,
                      size: 20,
                      color: AppColors.primary,
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                        value ?? placeholder,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          fontSize: 14,
                          color: value == null ? AppColors.textMuted : AppColors.textDark,
                        ),
                      ),
                    ),
                    if (busy)
                      const Padding(
                        padding: EdgeInsets.all(12),
                        child: SizedBox(
                          width: 18,
                          height: 18,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        ),
                      )
                    else if (onUseMyLocation != null)
                      IconButton(
                        tooltip: 'Use my current location',
                        icon: const Icon(Icons.my_location, color: AppColors.primary),
                        onPressed: onUseMyLocation,
                      ),
                    if (value != null && onClear != null)
                      IconButton(
                        tooltip: 'Clear',
                        icon: const Icon(Icons.close_rounded, color: AppColors.textMuted),
                        onPressed: onClear,
                      ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}
