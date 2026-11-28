package com.hua.mygov.govapp.integration.ports;

public interface EmailVerificationPort {
    // το   api   μας  θα βλεπει  αν  φαινεται  να  υοαρχει  το   email   μας
    boolean isDeliverable(String email);
}
