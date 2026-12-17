# 0005 — QR code tournant et intention de signature

- **Statut** : Remplacée par [0009](0009-signature-depuis-l-app.md) (signature possible sans scan) et [0016](0016-qr-code-signature-sur-telephone.md) (le QR sert à signer sur son téléphone ; plus de QR projeté ni d'intention de signature)
- **Date** : 2026-12-15

## Contexte
Le QR code doit prouver la **présence physique**. Un QR fixe peut être photographié et envoyé aux absents. Les utilisateurs ne sont pas techniciens : scanner doit suffire, sans application à installer.

## Décision
- Le QR contient une URL de l'application, scannée avec l'appareil photo natif du téléphone.
- Le jeton change toutes les **15 secondes** : `HMAC-SHA256(secret serveur, idCours + fenêtre de temps)`. Calculé à la volée, sans écriture en base. Le jeton de la fenêtre précédente reste accepté pour absorber la latence.
- Au scan, le back valide le jeton et crée une **intention de signature valable 5 minutes**, ce qui laisse le temps de se connecter puis de signer.
- Une notification peut prévenir que l'émargement est ouvert, mais **on ne peut jamais signer sans scanner**.

## Conséquences
- Un QR transmis par message devient invalide en quelques secondes.
- Aucun système n'est inviolable (un appel vidéo en direct reste possible) : le prof voit le compteur de présents en direct et le compare à la salle.
- Le scan par l'appareil photo natif évite d'exiger HTTPS pour l'accès caméra dans le navigateur.

## Alternatives écartées
- **QR fixe** : trivial à contourner.
- **Géolocalisation** : peu fiable en intérieur, permission intrusive, questions RGPD.
- **Signature depuis une notification** : ne prouve pas la présence.
