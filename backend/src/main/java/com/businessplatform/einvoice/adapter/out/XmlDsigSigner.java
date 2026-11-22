package com.businessplatform.einvoice.adapter.out;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.einvoice.application.port.ReceiptSigner;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * Signs with the XML signature built into Java: an enveloped RSA-SHA256 signature over the whole document, placed in
 * the UBL extension the tax office reads, with the certificate attached so anyone can check it.
 */
@Component
public class XmlDsigSigner implements ReceiptSigner {

    static final String SIGNATURE_ID = "SignatureSP";

    @Override
    public SignedXml sign(Document unsigned, byte[] pkcs12, char[] password) {
        var credential = open(pkcs12, password);
        try {
            var factory = XMLSignatureFactory.getInstance("DOM");
            var reference = factory.newReference("",
                    factory.newDigestMethod(DigestMethod.SHA256, null),
                    List.of(factory.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null)),
                    null, null);
            var signedInfo = factory.newSignedInfo(
                    factory.newCanonicalizationMethod(CanonicalizationMethod.INCLUSIVE, (C14NMethodParameterSpec) null),
                    factory.newSignatureMethod(SignatureMethod.RSA_SHA256, null),
                    Collections.singletonList(reference));
            var keyInfoFactory = factory.getKeyInfoFactory();
            var x509 = keyInfoFactory.newX509Data(List.of(credential.certificate().getSubjectX500Principal().getName(), credential.certificate()));
            var keyInfo = keyInfoFactory.newKeyInfo(List.of(x509));

            var context = new DOMSignContext(credential.key(), extensionContent(unsigned));
            context.setDefaultNamespacePrefix("ds");
            factory.newXMLSignature(signedInfo, keyInfo, null, SIGNATURE_ID, null).sign(context);

            var digest = unsigned.getElementsByTagNameNS(Ubl21Writer.DS, "DigestValue").item(0).getTextContent();
            return new SignedXml(serialize(unsigned), digest);
        } catch (GeneralSecurityException | javax.xml.crypto.MarshalException | javax.xml.crypto.dsig.XMLSignatureException exception) {
            throw new IllegalStateException("The receipt could not be signed", exception);
        }
    }

    @Override
    public CertificateFacts inspect(byte[] pkcs12, char[] password) {
        var certificate = open(pkcs12, password).certificate();
        return new CertificateFacts(certificate.getSubjectX500Principal().getName(),
                certificate.getNotBefore().toInstant().atZone(ZoneOffset.UTC).toLocalDate(),
                certificate.getNotAfter().toInstant().atZone(ZoneOffset.UTC).toLocalDate());
    }

    private record Credential(PrivateKey key, X509Certificate certificate) {
    }

    private static Credential open(byte[] pkcs12, char[] password) {
        try {
            var store = KeyStore.getInstance("PKCS12");
            store.load(new ByteArrayInputStream(pkcs12), password);
            for (var alias : Collections.list(store.aliases())) {
                if (store.isKeyEntry(alias) && store.getKey(alias, password) instanceof PrivateKey key
                        && store.getCertificate(alias) instanceof X509Certificate certificate) {
                    return new Credential(key, certificate);
                }
            }
            throw unusable("El archivo no trae una firma con su clave privada. Descarga el certificado en formato .pfx o .p12.");
        } catch (IOException exception) {
            throw unusable("No pudimos abrir el certificado. Revisa la contraseña y que el archivo sea .pfx o .p12.");
        } catch (GeneralSecurityException exception) {
            throw unusable("No pudimos abrir el certificado. Revisa la contraseña y que el archivo sea .pfx o .p12.");
        }
    }

    private static Element extensionContent(Document doc) {
        var holders = doc.getElementsByTagNameNS(Ubl21Writer.EXT, "ExtensionContent");
        if (holders.getLength() != 1) {
            throw new IllegalStateException("A receipt has exactly one place for its signature");
        }
        return (Element) holders.item(0);
    }

    private static byte[] serialize(Document doc) {
        try {
            var transformer = TransformerFactory.newDefaultInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.INDENT, "no");
            var out = new ByteArrayOutputStream();
            transformer.transform(new DOMSource(doc), new StreamResult(out));
            return out.toByteArray();
        } catch (TransformerException exception) {
            throw new IllegalStateException("The signed receipt could not be written", exception);
        }
    }

    private static DomainException unusable(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "CERTIFICATE_UNUSABLE", message);
    }
}
