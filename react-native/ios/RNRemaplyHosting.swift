// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import SwiftUI
import UIKit

extension UIView {
    /// The view controller this view is shown in, found through the responder chain.
    var remaplyParentViewController: UIViewController? {
        var responder: UIResponder? = next
        while let current = responder {
            if let controller = current as? UIViewController { return controller }
            responder = current.next
        }
        return nil
    }

    /// Shows `controller`'s view filling this view, as a child of the screen's view controller, so
    /// SwiftUI gets the safe area (status bar, Dynamic Island, home indicator) and appearance events.
    func remaplyEmbed(_ controller: UIViewController) {
        let parent = remaplyParentViewController
        parent?.addChild(controller)
        controller.view.frame = bounds
        controller.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        addSubview(controller.view)
        controller.didMove(toParent: parent)
    }
}

extension UIViewController {
    /// Undoes `remaplyEmbed`.
    func remaplyUnembed() {
        willMove(toParent: nil)
        view.removeFromSuperview()
        removeFromParent()
    }
}
