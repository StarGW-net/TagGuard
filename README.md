# Tag Monitor

I have a few MiLi MiTags that work with Googles Find Hub. Google recently introduced the feature "Notify when Left Behind".

I have been testing this feature and its pretty bad. It will notify 5minutes and/or 500meters away. This is no good for my usual scenario of leaving my bag on the back of a chair in bar or cafe. I'd be in a bus or a cab by then, and anyone could have made off with it.

The cheap bluetooth trackers work much better for this and alert as soon as you are out of bluetooth range.

(Note Chipolo Tags have their own app as well as using Google Find Hub. This app does "Notify when Left Behind". But Chipolo tags are much more expensive and I do not have any. My cheaper MiLi MiTags do not have their own app, and cannot be paired with any app.)

So I thought, would I write an app to check the Find Hub Tag bluetooth beacons and alert if these stop. The theory is sound, but in practice this is hard because the ID of the tags changes every 17minutes of so. Exactly to stop people tracking them!

Using [GoogleFindMyTools](https://github.com/leonboe1/GoogleFindMyTools) with some [tweaks](https://github.com/StarGW-net/GoogleFindMyTools) I was able to get the key for my tag. Note this key gets reset if the tag gets repaired with this or another phone.

I then used [BeaconSentinel](https://github.com/TB2415/BeaconSentinel) to calibrate the tags and find the time offset.

The tags use the Key and the time offset to produce an ID which tages roughly every 17minutes. Some tags like my Mili MiTags reset the time offset when they are switched off.

I then wrote an app to monitor for Tags and track my tag, given the key and initial offset. The app borrows the same logic from [BeaconSentinel](https://github.com/TB2415/BeaconSentinel). If the tags time offset is not too far out, the app will find it. If its too far skewed use [BeaconSentinel](https://github.com/TB2415/BeaconSentinel) to do the heavy lifting.

<img src="images/screenshot1.png" width="300">

I am testing it at the moment...

In SCAN_MODE_BALANCED we are missing beacons, so we get quite a lot of false positive alerts.

In SCAN_MODE_LOW_LATENCY we still miss beacons, but much less. I am testing the battery drain trade off.

