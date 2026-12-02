package com.sassyscreation.sassyscreationgui.controllers;

import javafx.scene.Node;
import javafx.stage.Stage;

/**
 * Abstract parent of the delete confirmation dialogs.
 * It holds what every delete dialog shares: the answer (confirmed), dragging and closing.
 * An abstract class cannot be created with "new"; only its children can be used.
 */
public abstract class BaseDialog {

    protected boolean confirmed = false;   // protected: the children can read and set it
    private double dragX;                  // private: only this class touches the drag math
    private double dragY;

    // ABSTRACT METHOD: the parent does not know which node is the dialog's card,
    // so every child must say it (its own "root").
    protected abstract Node getCard();

    // Lets the user drag the window by pressing anywhere on the card.
    protected void enableDrag() {
        Node card = getCard();
        card.setOnMousePressed(e -> {
            Stage stage = (Stage) card.getScene().getWindow();
            dragX = e.getScreenX() - stage.getX();
            dragY = e.getScreenY() - stage.getY();
        });
        card.setOnMouseDragged(e -> {
            Stage stage = (Stage) card.getScene().getWindow();
            stage.setX(e.getScreenX() - dragX);
            stage.setY(e.getScreenY() - dragY);
        });
    }

    // Closes the dialog window.
    protected void close() {
        ((Stage) getCard().getScene().getWindow()).close();
    }
}