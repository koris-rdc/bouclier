package com.cuervo.bouclier

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast

/** Dialogues du code secret, partagés par l'app et l'écran d'accueil. */
object PinUi {
    private fun toast(a: Activity, s: String) = Toast.makeText(a, s, Toast.LENGTH_SHORT).show()

    fun dialog(a: Activity, title: String, message: String, onOk: (String) -> Unit) {
        val field = EditText(a).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(6))
            gravity = Gravity.CENTER
            textSize = 26f
            letterSpacing = 0.4f
            setTextColor(Color.WHITE)
        }
        val box = FrameLayout(a).apply {
            setPadding(a.dp(24), a.dp(8), a.dp(24), 0)
            addView(field, FrameLayout.LayoutParams(-1, -2))
        }
        val dlg = AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setMessage(message)
            .setView(box)
            .setPositiveButton("Valider") { _, _ -> onOk(field.text.toString()) }
            .setNegativeButton("Annuler", null)
            .create()
        dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dlg.show()
        field.requestFocus()
    }

    fun create(a: Activity, then: () -> Unit) {
        dialog(a, "Crée ton code secret", "4 à 6 chiffres. Il protège tes apps cachées.") { pin ->
            if (pin.length < 4) {
                toast(a, "Le code doit avoir au moins 4 chiffres")
                return@dialog
            }
            dialog(a, "Confirme ton code", "Tape le même code encore une fois.") { again ->
                if (again == pin) {
                    LPrefs.setPin(a, pin)
                    toast(a, "Code secret enregistré")
                    then()
                } else {
                    toast(a, "Les deux codes ne sont pas pareils")
                }
            }
        }
    }

    /** Demande le code (ou le fait créer la première fois), puis continue. */
    fun ask(a: Activity, then: () -> Unit) {
        if (!LPrefs.hasPin(a)) {
            create(a, then)
            return
        }
        dialog(a, "Apps cachées", "Tape ton code secret.") { pin ->
            if (LPrefs.checkPin(a, pin)) then() else toast(a, "Code incorrect")
        }
    }
}
