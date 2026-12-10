import 'package:flutter/services.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import '../constants/app_constants.dart';
import '../state/habit_store.dart';
import '../utils/habit_math.dart';
import '../widgets/glass.dart';

class AddAppsSheet extends StatefulWidget {
  final HabitStore store;

  const AddAppsSheet({
    super.key,
    required this.store,
  });

  @override
  State<AddAppsSheet> createState() => _AddAppsSheetState();
}

class _AddAppsSheetState extends State<AddAppsSheet> {
  bool _isConnecting = false;
  bool _isSyncing = false;
  bool _copiedLink = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) {
        widget.store.syncStepTrackerConnection();
      }
    });
  }

  Future<void> _handleConnect() async {
    if (_isConnecting) return;
    setState(() => _isConnecting = true);
    try {
      final ok = await widget.store.connectStepTrackerApp();
      if (!mounted) return;
      _showToast(
        ok
            ? 'Connected to Steper!'
            : 'Install Steper first to connect.',
      );
    } finally {
      if (mounted) setState(() => _isConnecting = false);
    }
  }

  Future<void> _handleSyncNow() async {
    if (_isSyncing) return;
    setState(() => _isSyncing = true);
    try {
      await widget.store.syncStepTrackerConnection();
      if (!mounted) return;
      _showToast(
        'Synced ${formatCountWithCommas(widget.store.syncedSteps)} / ${formatCountWithCommas(widget.store.syncedStepGoal)} steps',
      );
    } finally {
      if (mounted) setState(() => _isSyncing = false);
    }
  }

  Future<void> _handleOpenApp() async {
    final opened = await widget.store.openStepTrackerApp();
    if (!mounted || opened) return;
    _showToast('Could not open Steper.');
  }

  Future<void> _handleDisconnect() async {
    await widget.store.disconnectStepTrackerApp();
    if (!mounted) return;
    _showToast('Disconnected from Steper.');
  }

  Future<void> _handleCopyUrl() async {
    await Clipboard.setData(
      const ClipboardData(text: HabitStore.stepTrackerDownloadUrl),
    );
    if (!mounted) return;
    setState(() => _copiedLink = true);
    _showToast('Download link copied!');
    Future<void>.delayed(const Duration(seconds: 2), () {
      if (mounted) setState(() => _copiedLink = false);
    });
  }

  Future<void> _handleDownload() async {
    final launched = await widget.store.openStepTrackerDownload();
    if (!mounted || launched) return;
    _showToast('Could not open browser. Copy the link above to download.');
  }

  void _showToast(String message) {
    final messenger = ScaffoldMessenger.maybeOf(context);
    if (messenger == null) return;
    messenger.hideCurrentSnackBar();
    messenger.showSnackBar(
      SnackBar(
        duration: const Duration(milliseconds: 1500),
        backgroundColor: AppColors.surfaceDark,
        content: Text(
          message,
          style: const TextStyle(color: Colors.white),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: widget.store,
      builder: (context, _) {
        final store = widget.store;
        final installed = store.isStepTrackerInstalled;
        final connected = installed && store.isStepTrackerConnected;
        final goal = store.syncedStepGoal > 0 ? store.syncedStepGoal : 10000;
        final steps = store.syncedSteps;
        final goalReached = store.syncedGoalReached || steps >= goal;
        final progress = (steps / goal).clamp(0.0, 1.0);

        return Align(
          alignment: Alignment.bottomCenter,
          heightFactor: 1.0,
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 448),
            child: GlassCard(
              enableBlur: true,
              blurSigma: 16,
              customBorderRadius:
                  const BorderRadius.vertical(top: Radius.circular(40)),
              backgroundColor: const Color(0xFF141416).withValues(alpha: 0.94),
              padding: EdgeInsets.fromLTRB(
                20,
                16,
                20,
                MediaQuery.of(context).padding.bottom + 28,
              ),
              child: SingleChildScrollView(
                physics: const BouncingScrollPhysics(),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Drag handle
                    Center(
                      child: Container(
                        width: 40,
                        height: 4,
                        margin: const EdgeInsets.only(bottom: 16),
                        decoration: BoxDecoration(
                          color: AppColors.cardSecondary,
                          borderRadius: BorderRadius.circular(999),
                        ),
                      ),
                    ),

                    // Sheet header
                    Row(
                      children: [
                        Container(
                          width: 40,
                          height: 40,
                          decoration: BoxDecoration(
                            shape: BoxShape.circle,
                            color: AppColors.blue.withValues(alpha: 0.14),
                            border: Border.all(
                              color: AppColors.blue.withValues(alpha: 0.32),
                            ),
                          ),
                          child: const Icon(
                            LucideIcons.plug,
                            size: 18,
                            color: AppColors.blue,
                          ),
                        ),
                        const SizedBox(width: 12),
                        const Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'Add Apps',
                                style: TextStyle(
                                  fontSize: 18,
                                  fontWeight: FontWeight.w700,
                                  color: Colors.white,
                                ),
                              ),
                              SizedBox(height: 2),
                              Text(
                                'CONNECTED HABIT INTEGRATIONS',
                                style: TextStyle(
                                  fontSize: 10,
                                  fontWeight: FontWeight.w700,
                                  color: AppColors.zinc500,
                                  letterSpacing: 1.2,
                                ),
                              ),
                            ],
                          ),
                        ),
                        BounceTap(
                          scaleDown: 0.9,
                          onTap: () => Navigator.of(context).pop(),
                          child: const GlassPanel(
                            borderRadius: 999,
                            padding: EdgeInsets.all(8),
                            child: Icon(
                              LucideIcons.x,
                              size: 16,
                              color: AppColors.zinc400,
                            ),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 20),

                    // Steper Integration Card
                    GlassPanel(
                      borderRadius: 24,
                      padding: const EdgeInsets.all(18),
                      backgroundColor: Colors.white.withValues(alpha: 0.05),
                      borderColor: connected
                          ? AppColors.iosGreen.withValues(alpha: 0.35)
                          : installed
                              ? AppColors.blue.withValues(alpha: 0.25)
                              : AppColors.borderSubtle,
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Container(
                                width: 44,
                                height: 44,
                                padding: const EdgeInsets.all(8),
                                decoration: BoxDecoration(
                                  color: Colors.black.withValues(alpha: 0.72),
                                  borderRadius: BorderRadius.circular(14),
                                  border: Border.all(
                                    color: connected
                                        ? Colors.white.withValues(alpha: 0.35)
                                        : AppColors.blue
                                            .withValues(alpha: 0.35),
                                  ),
                                ),
                                child: Image.asset(
                                  'assets/images/steper_icon.png',
                                  fit: BoxFit.contain,
                                  filterQuality: FilterQuality.high,
                                  color:
                                      connected ? Colors.white : AppColors.blue,
                                  colorBlendMode: BlendMode.srcIn,
                                ),
                              ),
                              const SizedBox(width: 12),
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Row(
                                      children: [
                                        const Flexible(
                                          child: Text(
                                            'Steper',
                                            maxLines: 1,
                                            overflow: TextOverflow.ellipsis,
                                            style: TextStyle(
                                              fontSize: 16,
                                              fontWeight: FontWeight.w700,
                                              color: Colors.white,
                                            ),
                                          ),
                                        ),
                                        const SizedBox(width: 8),
                                        _StatusBadge(
                                          installed: installed,
                                          connected: connected,
                                        ),
                                      ],
                                    ),
                                    const SizedBox(height: 4),
                                    Text(
                                      'Walk $goal Steps • Auto-syncs daily steps & ticks habit',
                                      style: const TextStyle(
                                        fontSize: 12,
                                        height: 1.35,
                                        color: AppColors.textSecondary,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            ],
                          ),
                          const SizedBox(height: 16),

                          if (!installed) ...[
                            Container(
                              padding: const EdgeInsets.all(12),
                              decoration: BoxDecoration(
                                color: Colors.black.withValues(alpha: 0.28),
                                borderRadius: BorderRadius.circular(14),
                                border: Border.all(
                                  color: Colors.white.withValues(alpha: 0.08),
                                ),
                              ),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  const Text(
                                    'DOWNLOAD LINK',
                                    style: TextStyle(
                                      fontSize: 9,
                                      fontWeight: FontWeight.w800,
                                      color: AppColors.zinc500,
                                      letterSpacing: 1.1,
                                    ),
                                  ),
                                  const SizedBox(height: 6),
                                  Row(
                                    children: [
                                      const Expanded(
                                        child: SelectableText(
                                          HabitStore.stepTrackerDownloadUrl,
                                          style: TextStyle(
                                            fontSize: 11,
                                            height: 1.35,
                                            color: AppColors.blue,
                                          ),
                                        ),
                                      ),
                                      const SizedBox(width: 8),
                                      BounceTap(
                                        scaleDown: 0.94,
                                        onTap: _handleCopyUrl,
                                        child: GlassPanel(
                                          borderRadius: 10,
                                          padding: const EdgeInsets.symmetric(
                                            horizontal: 10,
                                            vertical: 8,
                                          ),
                                          child: Row(
                                            mainAxisSize: MainAxisSize.min,
                                            children: [
                                              Icon(
                                                _copiedLink
                                                    ? LucideIcons.checkCircle
                                                    : LucideIcons.copy,
                                                size: 13,
                                                color: _copiedLink
                                                    ? AppColors.iosGreen
                                                    : Colors.white,
                                              ),
                                              const SizedBox(width: 5),
                                              Text(
                                                _copiedLink ? 'Copied' : 'Copy',
                                                style: TextStyle(
                                                  fontSize: 11,
                                                  fontWeight: FontWeight.w700,
                                                  color: _copiedLink
                                                      ? AppColors.iosGreen
                                                      : Colors.white,
                                                ),
                                              ),
                                            ],
                                          ),
                                        ),
                                      ),
                                    ],
                                  ),
                                ],
                              ),
                            ),
                            const SizedBox(height: 12),
                            BounceTap(
                              onTap: _handleDownload,
                              child: Container(
                                padding:
                                    const EdgeInsets.symmetric(vertical: 14),
                                decoration: BoxDecoration(
                                  color: AppColors.blue,
                                  borderRadius: BorderRadius.circular(14),
                                  boxShadow: [
                                    BoxShadow(
                                      color:
                                          AppColors.blue.withValues(alpha: 0.25),
                                      blurRadius: 14,
                                    ),
                                  ],
                                ),
                                child: const Row(
                                  mainAxisAlignment: MainAxisAlignment.center,
                                  children: [
                                    Icon(
                                      LucideIcons.download,
                                      size: 16,
                                      color: Colors.white,
                                    ),
                                    SizedBox(width: 8),
                                    Text(
                                      'Download Steper',
                                      style: TextStyle(
                                        fontSize: 14,
                                        fontWeight: FontWeight.w700,
                                        color: Colors.white,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            ),
                          ] else if (!connected) ...[
                            Container(
                              padding: const EdgeInsets.all(12),
                              decoration: BoxDecoration(
                                color: Colors.black.withValues(alpha: 0.24),
                                borderRadius: BorderRadius.circular(14),
                                border: Border.all(
                                  color: Colors.white.withValues(alpha: 0.08),
                                ),
                              ),
                              child: Text(
                                'Connecting automatically adds a white "Walk $goal Steps" ring to your Home screen and ticks your habit when your daily goal is met.',
                                style: const TextStyle(
                                  fontSize: 12,
                                  height: 1.4,
                                  color: AppColors.zinc400,
                                ),
                              ),
                            ),
                            const SizedBox(height: 12),
                            BounceTap(
                              onTap: _isConnecting ? null : _handleConnect,
                              child: Container(
                                padding:
                                    const EdgeInsets.symmetric(vertical: 14),
                                decoration: BoxDecoration(
                                  color: AppColors.blue,
                                  borderRadius: BorderRadius.circular(14),
                                  boxShadow: [
                                    BoxShadow(
                                      color:
                                          AppColors.blue.withValues(alpha: 0.25),
                                      blurRadius: 14,
                                    ),
                                  ],
                                ),
                                child: Row(
                                  mainAxisAlignment: MainAxisAlignment.center,
                                  children: [
                                    if (_isConnecting)
                                      const SizedBox(
                                        width: 16,
                                        height: 16,
                                        child: CircularProgressIndicator(
                                          strokeWidth: 2,
                                          color: Colors.white,
                                        ),
                                      )
                                    else
                                      const Icon(
                                        LucideIcons.link2,
                                        size: 16,
                                        color: Colors.white,
                                      ),
                                    const SizedBox(width: 8),
                                    Text(
                                      _isConnecting ? 'Connecting...' : 'Connect',
                                      style: const TextStyle(
                                        fontSize: 14,
                                        fontWeight: FontWeight.w700,
                                        color: Colors.white,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            ),
                          ] else ...[
                            // Live Synced Steps Panel
                            Container(
                              padding: const EdgeInsets.all(14),
                              decoration: BoxDecoration(
                                color: Colors.black.withValues(alpha: 0.28),
                                borderRadius: BorderRadius.circular(16),
                                border: Border.all(
                                  color: Colors.white.withValues(alpha: 0.08),
                                ),
                              ),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  Row(
                                    mainAxisAlignment:
                                        MainAxisAlignment.spaceBetween,
                                    children: [
                                      Expanded(
                                        child: Text(
                                          goalReached
                                              ? 'DAILY GOAL TICKED'
                                              : 'LIVE SYNCED STEPS',
                                          maxLines: 1,
                                          overflow: TextOverflow.ellipsis,
                                          style: TextStyle(
                                            fontSize: 10,
                                            fontWeight: FontWeight.w800,
                                            letterSpacing: 1.1,
                                            color: goalReached
                                                ? AppColors.iosGreen
                                                : AppColors.zinc400,
                                          ),
                                        ),
                                      ),
                                      const SizedBox(width: 8),
                                      Flexible(
                                        child: FittedBox(
                                          fit: BoxFit.scaleDown,
                                          alignment: Alignment.centerRight,
                                          child: Text(
                                            '$steps / $goal steps',
                                            style: const TextStyle(
                                              fontSize: 13,
                                              fontWeight: FontWeight.w700,
                                              color: Colors.white,
                                            ),
                                          ),
                                        ),
                                      ),
                                    ],
                                  ),
                                  const SizedBox(height: 10),
                                  ClipRRect(
                                    borderRadius: BorderRadius.circular(999),
                                    child: Container(
                                      height: 6,
                                      color:
                                          Colors.white.withValues(alpha: 0.08),
                                      alignment: Alignment.centerLeft,
                                      child: FractionallySizedBox(
                                        widthFactor: progress,
                                        child: Container(
                                          decoration: BoxDecoration(
                                            color: goalReached
                                                ? AppColors.iosGreen
                                                : Colors.white,
                                            borderRadius:
                                                BorderRadius.circular(999),
                                          ),
                                        ),
                                      ),
                                    ),
                                  ),
                                ],
                              ),
                            ),
                            const SizedBox(height: 12),
                            Row(
                              children: [
                                Expanded(
                                  child: BounceTap(
                                    onTap: _isSyncing ? null : _handleSyncNow,
                                    child: GlassPanel(
                                      borderRadius: 14,
                                      padding: const EdgeInsets.symmetric(
                                          vertical: 12),
                                      backgroundColor:
                                          AppColors.blue.withValues(alpha: 0.16),
                                      borderColor:
                                          AppColors.blue.withValues(alpha: 0.35),
                                      child: Row(
                                        mainAxisAlignment:
                                            MainAxisAlignment.center,
                                        children: [
                                          if (_isSyncing)
                                            const SizedBox(
                                              width: 14,
                                              height: 14,
                                              child: CircularProgressIndicator(
                                                strokeWidth: 2,
                                                color: AppColors.blue,
                                              ),
                                            )
                                          else
                                            const Icon(
                                              LucideIcons.refreshCw,
                                              size: 14,
                                              color: AppColors.blue,
                                            ),
                                          const SizedBox(width: 6),
                                          const Text(
                                            'Sync Now',
                                            style: TextStyle(
                                              fontSize: 13,
                                              fontWeight: FontWeight.w700,
                                              color: AppColors.blue,
                                            ),
                                          ),
                                        ],
                                      ),
                                    ),
                                  ),
                                ),
                                const SizedBox(width: 10),
                                Expanded(
                                  child: BounceTap(
                                    onTap: _handleOpenApp,
                                    child: GlassPanel(
                                      borderRadius: 14,
                                      padding: const EdgeInsets.symmetric(
                                          vertical: 12),
                                      backgroundColor:
                                          Colors.white.withValues(alpha: 0.08),
                                      child: const Row(
                                        mainAxisAlignment:
                                            MainAxisAlignment.center,
                                        children: [
                                          Icon(
                                            LucideIcons.externalLink,
                                            size: 14,
                                            color: Colors.white,
                                          ),
                                          SizedBox(width: 6),
                                          Text(
                                            'Open App',
                                            style: TextStyle(
                                              fontSize: 13,
                                              fontWeight: FontWeight.w700,
                                              color: Colors.white,
                                            ),
                                          ),
                                        ],
                                      ),
                                    ),
                                  ),
                                ),
                              ],
                            ),
                            const SizedBox(height: 10),
                            BounceTap(
                              onTap: _handleDisconnect,
                              child: Container(
                                padding:
                                    const EdgeInsets.symmetric(vertical: 12),
                                decoration: BoxDecoration(
                                  color: AppColors.red.withValues(alpha: 0.14),
                                  borderRadius: BorderRadius.circular(14),
                                  border: Border.all(
                                    color:
                                        AppColors.red.withValues(alpha: 0.25),
                                  ),
                                ),
                                child: const Row(
                                  mainAxisAlignment: MainAxisAlignment.center,
                                  children: [
                                    Icon(
                                      LucideIcons.unlink,
                                      size: 14,
                                      color: AppColors.red,
                                    ),
                                    SizedBox(width: 6),
                                    Text(
                                      'Disconnect',
                                      style: TextStyle(
                                        fontSize: 13,
                                        fontWeight: FontWeight.w700,
                                        color: AppColors.red,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        );
      },
    );
  }
}

class _StatusBadge extends StatelessWidget {
  final bool installed;
  final bool connected;

  const _StatusBadge({
    required this.installed,
    required this.connected,
  });

  @override
  Widget build(BuildContext context) {
    final String label;
    final Color color;
    if (connected) {
      label = 'CONNECTED';
      color = AppColors.iosGreen;
    } else if (installed) {
      label = 'READY';
      color = AppColors.blue;
    } else {
      label = 'NOT INSTALLED';
      color = AppColors.orange;
    }

    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 3),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.16),
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: color.withValues(alpha: 0.42)),
      ),
      child: Text(
        label,
        style: TextStyle(
          fontSize: 8,
          fontWeight: FontWeight.w800,
          color: color,
          letterSpacing: 0.8,
        ),
      ),
    );
  }
}
