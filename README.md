# TV Pad

> Une seule app, deux modes : **Manette** (GeForce NOW) et **Télécommande & clavier** (joystick, retour/accueil, volume, saisie directe, copier-coller). Les deux modes partagent le même appareil Bluetooth côté TV : pas de réappairage pour passer de l'un à l'autre.

Transforme un téléphone Android en **manette Bluetooth** pour une TV Android / Google TV (TCL…),
avec une disposition proche de la manette tactile GeForce NOW.

Le téléphone utilise le profil Bluetooth **HID Device** : la TV le voit comme une vraie manette
(Xbox-like). **Rien à installer sur la TV**, GeForce NOW la détecte comme n'importe quelle manette.

## Compiler

**Option A — Android Studio** : ouvrir le dossier, laisser Gradle se synchroniser, Run ▶ sur le téléphone.

**Option B — sans Android Studio** : pousser le dossier sur un repo GitHub. Le workflow
`.github/workflows/build.yml` compile l'APK ; il est téléchargeable dans l'onglet *Actions* > dernier run > *Artifacts*.

Prérequis téléphone : Android 9+.

## Première connexion

1. Ouvrir **GFN Pad** sur le téléphone, accepter la permission Bluetooth (l'app active le mode manette).
2. Sur la TV : *Paramètres > Télécommandes et accessoires > Associer un accessoire* (rend la TV visible).
3. Sur le téléphone : bouton **Ouvrir les réglages Bluetooth** → appairer la TV.
4. Revenir dans GFN Pad → toucher le nom de la TV dans la liste → « ✅ Connecté ».
5. **Ouvrir la manette**, lancer GeForce NOW sur la TV.

Ensuite, l'app se reconnecte automatiquement à la dernière TV à chaque ouverture.

## Commandes

| Zone | Boutons |
|---|---|
| Haut gauche / droite | LT, LB / RT, RB |
| Centre | View, Home (bouton Xbox), Menu |
| Gauche | Stick gauche, croix directionnelle, L3 |
| Droite | A B X Y, stick droit, R3 |

Multi-touch complet ; on peut glisser d'un bouton à l'autre (ex. A → B).

## Dépannage

- **« ne prend pas en charge le mode manette »** : certains constructeurs désactivent le profil HID Device ; pas de contournement sans root.
- **Connecté mais aucune réaction dans GFN** : supprimer l'appairage des deux côtés, puis refaire l'appairage *avec l'app ouverte*
  (la TV doit découvrir le service manette au moment de l'appairage).
- **La TV ne voit pas le téléphone dans « Associer un accessoire »** : normal, Android TV filtre les téléphones — il faut appairer depuis le téléphone (étape 3).

## Détails techniques

- `HidGamepad.kt` : enregistrement HID (`BluetoothHidDevice`), descripteur de rapport : 15 boutons, hat switch, sticks X/Y + Z/Rz, gâchettes Brake/Accelerator.
- `GamepadView.kt` : dessin et gestion tactile.
- Mapping des boutons : cf. `GamepadState.kt` (ordre `BTN_GAMEPAD` du noyau Linux → keycodes Android standards).
