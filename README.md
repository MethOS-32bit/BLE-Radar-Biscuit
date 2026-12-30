<img src='/metadata/en-US/images/header.png'/>

# BLE Radar Biscuit

A fork of [BLE Radar](https://github.com/BLE-Research-Group/MetaRadar) which scans with an external Biscuit device.

**[Download the latest APK](https://github.com/MethOS-32bit/BLE-Radar-Biscuit/releases/latest/download/BLE-Radar-Biscuit.apk)**. It is built and released automatically after each change.

The badges below lead to the original app, which works without a Biscuit.

<!-- <a href='https://play.google.com/store/apps/details?id=f.cking.software&pcampaignid=pcampaignidMKT-Other-global-all-co-prtnr-py-PartBadge-Mar2515-1'><img alt='Get it on Google Play' src='https://github.com/BLE-Research-Group/MetaRadar/assets/18288554/dd3fc41a-9b51-4747-9a2c-57b37d4706aa' width='200'/></a> -->
<a href='https://github.com/BLE-Research-Group/MetaRadar/releases?q=Release+Build&expanded=true'><img alt='Get it on IzzyOnDroid' src='https://github.com/BLE-Research-Group/MetaRadar/assets/18288554/b1cb44a9-3fd4-4f83-8700-485c10b090ba' width='200'/></a>
<a href='https://f-droid.org/en/packages/f.cking.software/'><img alt='Get it on F-Droid' src='https://github.com/BLE-Research-Group/MetaRadar/assets/18288554/c03a0cf2-b39a-4344-adb8-d4cde7ce4b61' width='200'/></a>
<a href='https://android.izzysoft.de/repo/apk/f.cking.software'><img alt='Get it on IzzyOnDroid' src='https://github.com/BLE-Research-Group/MetaRadar/assets/18288554/c0c85c9f-edc8-4fc7-97b1-bda925bf0833' width='200'/></a>

> [!WARNING]
> This project is developed **solely for educational, security research, and personal investigative purposes**. **The author does not endorse or encourage any use of this software for unlawful or unethical activities**. You are **solely responsible** for ensuring your use of this tool complies with all applicable laws and regulations.

Bluetooth Low Energy (BLE) is a widely used wireless protocol that powers a huge variety of devices around you — from headphones, smartwatches, and fitness trackers to AirTags, IoT devices, game controllers, and even modern intimate gadgets. BLE devices communicate by broadcasting small packets of data, which can include device identifiers, metadata, and other information necessary for connectivity.

These broadcasts, while essential for device functionality, can also be used to track your presence and movements. For example, a cheap pair of wireless headphones may expose a persistent identifier publicly. Anyone listening to BLE packets nearby — whether governments, companies, or malicious actors — could potentially use that information to track you without your consent.

Fortunately, many modern devices implement privacy features in BLE to prevent tracking, such as randomized addresses and limited advertising. BLE Radar helps you distinguish between devices that protect your privacy and those that might be trackable. By analyzing BLE traffic in your surroundings, the app gives you insight into which devices are safe to use.

Beyond analysis, BLE Radar can help protect you in real-time. The app can alert you when a suspicious device is nearby or if a device is moving with you over time, giving you an early warning against potential stalking or unwanted tracking. You can configure alerts based on device identifiers, types, or behaviors to fit your security needs.

By making this app, the goal is to empower you with knowledge and control over the BLE devices in your environment. Understanding which devices are broadcasting trackable information and which are privacy-conscious allows you to make informed decisions about what you use, wear, and interact with daily.

In general, the app is capable:
* Scan, analyze and track Bluetooth devices around;
* Create flexible filters for the radar;
* Deep analysis of the scanned BLE devices, getting data from the available GATT services;
* Gatt services Explorer;
* Define the device type by metadata;
* Define approximate distance to the device.

This application does not share your personal data or geolocation, all work is offline.

## Scanning with a Biscuit

This fork collects devices with an external [Biscuit](https://codehedge.github.io/Biscuit-Wiki/) scanner instead of the phone's own radio. It is on by default and can be changed in *Settings → Scan only with Biscuit*.

1. Turn on the Biscuit and close the Biscuit Manager app, otherwise the Biscuit may be busy.
2. Start scanning. The app connects to the closest Biscuit and remembers it. Use *Forget this Biscuit* to switch to another one.

Name, address, signal level, manufacturer, AirDrop contacts, services and raw data come from the Biscuit when it reports them. The location still comes from the phone. Biscuit does not report the device class, pairing and connectability, and deep analysis is disabled because it uses the phone's radio.

<img src='/metadata/en-US/images/phoneScreenshots/Screenshot_2.png' width='200'/> <img src='/metadata/en-US/images/phoneScreenshots/Screenshot_4.png' width='200'/> <img src='/metadata/en-US/images/phoneScreenshots/Screenshot_5.png' width='200'/> <img src='/metadata/en-US/images/phoneScreenshots/Screenshot_7.png' width='200'/>

## Data sources of device identification

* Company identifiers: [Nordic Semiconductor numbers database](https://github.com/NordicSemiconductor/bluetooth-numbers-database)
* Hardware vendors: IEEE registry from [arp-scan](https://github.com/royhills/arp-scan) (GPLv3)
* Apple formats: [AirGuard](https://github.com/seemoo-lab/AirGuard) and [Theengs Decoder](https://github.com/theengs/decoder)
