import 'package:flutter/widgets.dart';
import 'package:go_router/go_router.dart';

import 'routes.dart';

extension SafeGoRouterPop on BuildContext {
  /// Thoát màn live chat — ưu tiên pop stack, fallback theo role.
  void leaveLiveChat({String? role}) {
    if (canPop()) {
      pop();
      return;
    }
    go(AppRoutes.studentTutor);
  }
}
