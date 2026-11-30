import 'package:flutter/widgets.dart';
import 'package:go_router/go_router.dart';

/// Back (Android back gesture/button) on a shell tab that has nothing to pop
/// returns to the role's home tab instead of closing the app.
///
/// Pushed sub-pages are popped by the shell navigator before this runs, so
/// iOS edge-swipe and in-page back keep working unchanged.
class ShellBackHandler extends StatelessWidget {
  const ShellBackHandler({
    super.key,
    required this.location,
    required this.homeRoute,
    required this.child,
  });

  final String location;
  final String homeRoute;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final atHome = location == homeRoute || location.startsWith('$homeRoute/');
    return PopScope(
      canPop: atHome,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop || atHome) return;
        context.go(homeRoute);
      },
      child: child,
    );
  }
}
