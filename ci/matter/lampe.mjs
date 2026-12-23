// Virtuelle Matter-Lampe für den Test ohne echtes Gerät. Aufruf: node lampe.mjs (neben node_modules von matter-server)
import { ServerNode, VendorId } from "@matter/main";
import { OnOffLightDevice } from "@matter/main/devices/on-off-light";

const node = await ServerNode.create({
    id: "testlampe",
    network: { port: 5550 },
    commissioning: { passcode: 20202021, discriminator: 3840 },
    productDescription: { name: "Testlampe", deviceType: OnOffLightDevice.deviceType },
    basicInformation: {
        vendorName: "HA-Pocket", vendorId: VendorId(0xfff1), nodeLabel: "Testlampe", productName: "Testlampe",
        productLabel: "Testlampe", productId: 0x8000, serialNumber: "test-1", uniqueId: "test-1",
    },
});
const lampe = await node.add(OnOffLightDevice, { id: "licht" });
lampe.events.onOff.onOff$Changed.on((an) => console.log(`LAMPE ${an ? "AN" : "AUS"}`));
await node.start();
console.log("LAMPE BEREIT");
